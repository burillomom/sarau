import { useEffect, useMemo, useState } from "react";
import { Check, ChevronDown, ChevronRight, CornerDownRight, Loader2, Plus, Search, Tag, X } from "lucide-react";
import type {
  Album,
  Artist,
  GenreHierarchyResponse,
  GenreTreeNode,
  GenreWriteResult,
  Track,
} from "../types/protocol";
import {
  buildCoverUrl,
  getGenreTree,
  setGenreParent,
  updateAlbumGenres,
  updateArtistGenres,
  updateTrackGenres,
} from "../lib/api";
import { useSarauStore } from "../store/useSarauStore";

export type GenreEditorTarget =
  | { kind: "album"; album: Album; trackCount: number }
  | { kind: "track"; track: Track }
  | { kind: "artist"; artist: Artist; albumCount: number };

function ancestorsFor(genre: string, parentMap: Record<string, string>): string[] {
  const chain: string[] = [];
  const visited = new Set([genre.toLowerCase()]);
  const lookup = (g: string) =>
    Object.entries(parentMap).find(([k]) => k.toLowerCase() === g.toLowerCase())?.[1];
  let cur = lookup(genre);
  while (cur) {
    const k = cur.toLowerCase();
    if (visited.has(k)) break;
    visited.add(k);
    chain.push(cur);
    cur = lookup(cur);
  }
  return chain.reverse();
}

function expandWithAncestors(leaves: string[], parentMap: Record<string, string>): string[] {
  const seen = new Set<string>();
  const out: string[] = [];
  for (const leaf of leaves) {
    for (const anc of ancestorsFor(leaf, parentMap)) {
      if (!seen.has(anc.toLowerCase())) {
        seen.add(anc.toLowerCase());
        out.push(anc);
      }
    }
    if (!seen.has(leaf.toLowerCase())) {
      seen.add(leaf.toLowerCase());
      out.push(leaf);
    }
  }
  return out;
}

function extractLeaves(all: string[], parentMap: Record<string, string>): string[] {
  const implied = new Set<string>();
  for (const g of all) {
    for (const anc of ancestorsFor(g, parentMap)) {
      implied.add(anc.toLowerCase());
    }
  }
  const leaves = all.filter((g) => !implied.has(g.toLowerCase()));
  return leaves.length > 0 ? leaves : all;
}

function filterTreeNodes(nodes: GenreTreeNode[], query: string): GenreTreeNode[] {
  const q = query.trim().toLowerCase();
  if (!q) return nodes;
  const out: GenreTreeNode[] = [];
  for (const node of nodes) {
    const matchingKids = filterTreeNodes(node.children, q);
    if (node.name.toLowerCase().includes(q) || matchingKids.length > 0) {
      out.push({ ...node, children: matchingKids });
    }
  }
  return out;
}

export function GenreEditorModal({
  target,
  onClose,
  onSaved,
}: {
  target: GenreEditorTarget | null;
  onClose: () => void;
  onSaved: (result: GenreWriteResult) => void;
}) {
  const config = useSarauStore((s) => s.config);
  const [tree, setTree] = useState<GenreHierarchyResponse | null>(null);
  const [loading, setLoading] = useState(false);
  const [saving, setSaving] = useState(false);
  const [creating, setCreating] = useState(false);
  const [error, setError] = useState<string | null>(null);
  const [selectedLeaves, setSelectedLeaves] = useState<string[]>([]);
  const [expandAncestors, setExpandAncestors] = useState(true);
  const [artistMode, setArtistMode] = useState<"replace" | "add">("replace");
  const [search, setSearch] = useState("");
  const [newParent, setNewParent] = useState("");
  const [expanded, setExpanded] = useState<Record<string, boolean>>({});

  useEffect(() => {
    if (!target) return;
    let cancelled = false;
    setLoading(true);
    setError(null);
    setSearch("");
    setNewParent("");
    getGenreTree(config)
      .then((resp) => {
        if (cancelled) return;
        setTree(resp);
        const initialRaw =
          target.kind === "album"
            ? target.album.genres?.length
              ? target.album.genres
              : target.album.genre
                ? [target.album.genre]
                : []
            : target.kind === "track"
              ? target.track.genres?.length
                ? target.track.genres
                : target.track.genre
                  ? [target.track.genre]
                  : []
              : [];
        const leaves = extractLeaves(initialRaw, resp.parent_map);
        setSelectedLeaves(leaves);
        const nextExp: Record<string, boolean> = {};
        for (const leaf of leaves) {
          for (const anc of ancestorsFor(leaf, resp.parent_map)) {
            nextExp[anc.toLowerCase()] = true;
          }
        }
        if (Object.keys(nextExp).length === 0) {
          for (const root of resp.roots.slice(0, 2)) {
            nextExp[root.name.toLowerCase()] = true;
          }
        }
        setExpanded(nextExp);
        setLoading(false);
      })
      .catch((err) => {
        if (!cancelled) {
          setError(err instanceof Error ? err.message : "Erro ao carregar gêneros.");
          setLoading(false);
        }
      });
    return () => {
      cancelled = true;
    };
  }, [config, target]);

  const parentMap = tree?.parent_map ?? {};
  const preview = useMemo(
    () => (expandAncestors ? expandWithAncestors(selectedLeaves, parentMap) : selectedLeaves),
    [expandAncestors, parentMap, selectedLeaves],
  );
  const autoAncestors = useMemo(() => {
    const leafSet = new Set(selectedLeaves.map((g) => g.toLowerCase()));
    return preview.filter((g) => !leafSet.has(g.toLowerCase()));
  }, [preview, selectedLeaves]);

  const filteredRoots = useMemo(
    () => filterTreeNodes(tree?.roots ?? [], search),
    [search, tree?.roots],
  );
  const exactExists = useMemo(() => {
    const q = search.trim().toLowerCase();
    return Boolean(q && tree?.flat.some((g) => g.name.toLowerCase() === q));
  }, [search, tree?.flat]);

  if (!target) return null;

  const title =
    target.kind === "album"
      ? target.album.name
      : target.kind === "track"
        ? target.track.title
        : target.artist.name;
  const subtitle =
    target.kind === "album"
      ? `${target.album.artist} · ${target.trackCount} faixas`
      : target.kind === "track"
        ? `${target.track.artist} · ${target.track.album}`
        : `${target.albumCount} álbuns · edição em lote`;
  const coverId =
    target.kind === "album"
      ? target.album.cover_art_id
      : target.kind === "track"
        ? target.track.cover_art_id
        : target.artist.cover_art_id;
  const coverUrl = buildCoverUrl(config, coverId, 128);

  const toggleLeaf = (name: string) => {
    setSelectedLeaves((prev) =>
      prev.some((g) => g.toLowerCase() === name.toLowerCase())
        ? prev.filter((g) => g.toLowerCase() !== name.toLowerCase())
        : [...prev, name],
    );
  };

  const handleCreate = async () => {
    const name = search.trim();
    if (!name) return;
    setCreating(true);
    setError(null);
    try {
      const resp = await setGenreParent(config, {
        genre: name,
        parent: newParent || null,
        propagate_to_files: false,
      });
      setTree(resp.tree);
      if (!selectedLeaves.some((g) => g.toLowerCase() === name.toLowerCase())) {
        setSelectedLeaves((prev) => [...prev, name]);
      }
      if (newParent) {
        setExpanded((prev) => ({ ...prev, [newParent.toLowerCase()]: true }));
      }
      setSearch("");
    } catch (err) {
      setError(err instanceof Error ? err.message : "Erro ao criar gênero.");
    } finally {
      setCreating(false);
    }
  };

  const handleSave = async () => {
    setSaving(true);
    setError(null);
    const body = {
      genres: selectedLeaves,
      expand_ancestors: expandAncestors,
      ...(target.kind === "artist" ? { mode: artistMode } : {}),
    };
    try {
      const res =
        target.kind === "album"
          ? await updateAlbumGenres(config, target.album.id, body)
          : target.kind === "track"
            ? await updateTrackGenres(config, target.track.id, body)
            : await updateArtistGenres(config, target.artist.id, body);
      onSaved(res);
    } catch (err) {
      setError(err instanceof Error ? err.message : "Erro ao salvar tags.");
    } finally {
      setSaving(false);
    }
  };

  const renderNode = (node: GenreTreeNode, depth: number) => {
    const isSel = selectedLeaves.some((g) => g.toLowerCase() === node.name.toLowerCase());
    const isAuto = !isSel && autoAncestors.some((g) => g.toLowerCase() === node.name.toLowerCase());
    const hasKids = node.children.length > 0;
    const isExp = Boolean(search.trim()) || Boolean(expanded[node.name.toLowerCase()]);

    return (
      <div key={node.name}>
        <div
          className="flex cursor-pointer items-center gap-2 rounded-lg px-2 py-1.5 hover:bg-surface-hover"
          style={{ paddingLeft: `${8 + depth * 18}px` }}
          onClick={() => toggleLeaf(node.name)}
        >
          {hasKids ? (
            <button
              type="button"
              onClick={(e) => {
                e.stopPropagation();
                setExpanded((prev) => ({ ...prev, [node.name.toLowerCase()]: !isExp }));
              }}
              className="rounded p-0.5 text-ink-muted hover:text-ink"
            >
              {isExp ? <ChevronDown className="h-3.5 w-3.5" /> : <ChevronRight className="h-3.5 w-3.5" />}
            </button>
          ) : (
            <span className="w-4" />
          )}
          <span
            className={`min-w-0 flex-1 truncate text-sm ${
              isSel ? "font-semibold text-accent-strong" : isAuto ? "text-ink-muted" : "text-ink"
            }`}
          >
            {node.name}
          </span>
          {node.album_count > 0 && (
            <span className="text-[11px] tabular-nums text-ink-subtle">{node.album_count}</span>
          )}
          <span
            className={`flex h-5 w-5 items-center justify-center rounded-full ${
              isSel
                ? "bg-accent text-accent-ink"
                : isAuto
                  ? "bg-accent/20 text-accent-strong"
                  : "bg-surface text-transparent"
            }`}
          >
            <Check className="h-3 w-3" />
          </span>
        </div>
        {hasKids && isExp && <div>{node.children.map((kid) => renderNode(kid, depth + 1))}</div>}
      </div>
    );
  };

  return (
    <div
      className="fixed inset-0 z-50 flex items-center justify-center bg-black/65 p-4 backdrop-blur-sm"
      onClick={() => {
        if (!saving) onClose();
      }}
    >
      <div
        className="flex max-h-[88vh] w-full max-w-xl flex-col gap-4 overflow-hidden rounded-2xl border border-border-subtle bg-surface p-5 shadow-2xl"
        onClick={(e) => e.stopPropagation()}
      >
        <div className="flex items-center gap-3">
          {coverUrl ? (
            <img
              src={coverUrl}
              alt={title}
              className={`h-12 w-12 shrink-0 object-cover ${
                target.kind === "artist" ? "rounded-full" : "rounded-lg"
              }`}
            />
          ) : (
            <div className="flex h-12 w-12 shrink-0 items-center justify-center rounded-lg bg-surface-elevated text-ink-subtle">
              <Tag className="h-5 w-5" />
            </div>
          )}
          <div className="min-w-0 flex-1">
            <h2 className="truncate text-base font-bold text-ink">Editar gêneros</h2>
            <p className="truncate text-sm text-ink-muted">{title}</p>
            <p className="truncate text-xs text-ink-subtle">{subtitle}</p>
          </div>
          <button
            type="button"
            disabled={saving}
            onClick={onClose}
            className="rounded-lg p-1.5 text-ink-muted hover:bg-surface-hover hover:text-ink"
          >
            <X className="h-4 w-4" />
          </button>
        </div>

        {tree && !tree.tag_editing_enabled && (
          <div className="rounded-xl bg-amber-500/10 px-3 py-2 text-xs text-amber-300">
            Edição direta de tags desabilitada: monte a pasta de músicas em SARAU_MUSIC_DIR.
          </div>
        )}

        {target.kind === "artist" && (
          <div className="grid grid-cols-2 gap-1 rounded-xl bg-surface-elevated p-1 text-xs font-medium">
            {(["replace", "add"] as const).map((m) => (
              <button
                key={m}
                type="button"
                onClick={() => setArtistMode(m)}
                className={`rounded-lg py-1.5 ${
                  artistMode === m ? "bg-accent/20 text-accent-strong" : "text-ink-muted hover:text-ink"
                }`}
              >
                {m === "replace" ? "Substituir tags" : "Adicionar às atuais"}
              </button>
            ))}
          </div>
        )}

        <div className="flex flex-col gap-2 rounded-xl bg-surface-elevated p-3">
          <div className="flex items-center justify-between gap-2 text-xs">
            <span className="font-semibold text-ink-muted">
              {selectedLeaves.length === 0
                ? "Nenhum gênero selecionado"
                : `Tags que serão gravadas (${preview.length})`}
            </span>
            <label className="flex cursor-pointer items-center gap-1.5 text-ink-muted">
              <input
                type="checkbox"
                checked={expandAncestors}
                onChange={(e) => setExpandAncestors(e.target.checked)}
                className="accent-[var(--color-accent)]"
              />
              <span>Expandir pais</span>
            </label>
          </div>
          {selectedLeaves.length > 0 && (
            <div className="flex flex-wrap gap-1.5">
              {selectedLeaves.map((g) => (
                <button
                  key={g}
                  type="button"
                  onClick={() => toggleLeaf(g)}
                  className="inline-flex items-center gap-1 rounded-full bg-accent/18 px-2.5 py-1 text-xs font-semibold text-accent-strong hover:bg-accent/28"
                >
                  <span>{g}</span>
                  <X className="h-3 w-3" />
                </button>
              ))}
              {autoAncestors.map((anc) => (
                <span
                  key={anc}
                  className="inline-flex items-center gap-1 rounded-full bg-surface px-2.5 py-1 text-[11px] text-ink-muted"
                >
                  <CornerDownRight className="h-3 w-3 text-ink-subtle" />
                  <span>{anc}</span>
                </span>
              ))}
            </div>
          )}
        </div>

        <div className="relative">
          <Search className="pointer-events-none absolute top-1/2 left-3 h-4 w-4 -translate-y-1/2 text-ink-subtle" />
          <input
            type="text"
            value={search}
            onChange={(e) => setSearch(e.target.value)}
            placeholder="Buscar ou criar gênero..."
            className="w-full rounded-xl border border-border-subtle bg-surface-elevated py-2 pr-3 pl-9 text-sm text-ink placeholder:text-ink-subtle focus:border-accent focus:outline-none"
          />
        </div>

        {search.trim().length >= 2 && !exactExists && tree && (
          <div className="flex flex-wrap items-center gap-2 rounded-xl bg-accent/12 px-3 py-2 text-xs">
            <span className="font-semibold text-ink">Criar "{search.trim()}"</span>
            <select
              value={newParent}
              onChange={(e) => setNewParent(e.target.value)}
              className="rounded-lg bg-surface px-2 py-1 text-xs text-ink"
            >
              <option value="">Raiz (principal)</option>
              {tree.flat.map((g) => (
                <option key={g.name} value={g.name}>
                  Pai: {g.name}
                </option>
              ))}
            </select>
            <button
              type="button"
              disabled={creating}
              onClick={handleCreate}
              className="ml-auto inline-flex items-center gap-1 rounded-full bg-accent px-3 py-1 font-semibold text-accent-ink hover:bg-accent-strong"
            >
              {creating ? <Loader2 className="h-3 w-3 animate-spin" /> : <Plus className="h-3 w-3" />}
              <span>Criar</span>
            </button>
          </div>
        )}

        <div className="min-h-[160px] flex-1 overflow-y-auto rounded-xl bg-surface-elevated p-2">
          {loading ? (
            <div className="flex h-36 items-center justify-center text-ink-muted">
              <Loader2 className="h-5 w-5 animate-spin" />
            </div>
          ) : (
            filteredRoots.map((root) => renderNode(root, 0))
          )}
        </div>

        {error && <p className="text-xs text-red-400">{error}</p>}

        <div className="flex items-center justify-end gap-2">
          <button
            type="button"
            disabled={saving}
            onClick={onClose}
            className="rounded-full px-4 py-2 text-sm text-ink-muted hover:bg-surface-hover hover:text-ink"
          >
            Cancelar
          </button>
          <button
            type="button"
            disabled={saving || loading || !tree?.tag_editing_enabled}
            onClick={handleSave}
            className="btn-press inline-flex items-center gap-2 rounded-full bg-accent px-5 py-2 text-sm font-semibold text-accent-ink hover:bg-accent-strong disabled:opacity-50"
          >
            {saving ? <Loader2 className="h-4 w-4 animate-spin" /> : <Check className="h-4 w-4" />}
            <span>{saving ? "Gravando nos arquivos..." : "Salvar nas tags"}</span>
          </button>
        </div>
      </div>
    </div>
  );
}
