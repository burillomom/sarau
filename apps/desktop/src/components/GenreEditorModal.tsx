import { useEffect, useMemo, useState } from "react";
import {
  ArrowUpToLine,
  Check,
  ChevronDown,
  ChevronRight,
  CornerDownRight,
  FolderTree,
  Loader2,
  Move,
  Pencil,
  Plus,
  RefreshCw,
  Search,
  Tag,
  Trash2,
  X,
} from "lucide-react";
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
  removeGenre,
  renameGenre,
  setGenreParent,
  syncGenreHierarchy,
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

function findNode(nodes: GenreTreeNode[], name: string): GenreTreeNode | null {
  for (const n of nodes) {
    if (n.name.toLowerCase() === name.toLowerCase()) return n;
    const hit = findNode(n.children, name);
    if (hit) return hit;
  }
  return null;
}

function collectSubtreeNames(node: GenreTreeNode | null): Set<string> {
  const out = new Set<string>();
  if (!node) return out;
  const walk = (cur: GenreTreeNode) => {
    out.add(cur.name.toLowerCase());
    for (const kid of cur.children) walk(kid);
  };
  walk(node);
  return out;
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
  const [treeBusy, setTreeBusy] = useState(false);
  const [modalTab, setModalTab] = useState<"select" | "organize">("select");
  const [error, setError] = useState<string | null>(null);
  const [notice, setNotice] = useState<string | null>(null);
  const [selectedLeaves, setSelectedLeaves] = useState<string[]>([]);
  const [expandAncestors, setExpandAncestors] = useState(true);
  const [artistMode, setArtistMode] = useState<"replace" | "add">("replace");
  const [search, setSearch] = useState("");
  const [expanded, setExpanded] = useState<Record<string, boolean>>({});

  // Inline tree organization state
  const [movingGenre, setMovingGenre] = useState<string | null>(null);
  const [draggingGenre, setDraggingGenre] = useState<string | null>(null);
  const [dragOverTarget, setDragOverTarget] = useState<string | null>(null);
  const [propagateMove, setPropagateMove] = useState(true);
  const [addingUnder, setAddingUnder] = useState<string | null>(null);
  const [addInput, setAddInput] = useState("");
  const [renamingGenre, setRenamingGenre] = useState<string | null>(null);
  const [renameInput, setRenameInput] = useState("");
  const [deletingGenre, setDeletingGenre] = useState<string | null>(null);
  const [removeFromFiles, setRemoveFromFiles] = useState(true);

  useEffect(() => {
    if (!target) return;
    let cancelled = false;
    setLoading(true);
    setError(null);
    setNotice(null);
    setSearch("");
    setModalTab("select");
    setMovingGenre(null);
    setAddingUnder(null);
    setRenamingGenre(null);
    setDeletingGenre(null);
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

  const activeSource = movingGenre ?? draggingGenre;
  const blockedTargets = useMemo(() => {
    if (!activeSource || !tree) return new Set<string>();
    return collectSubtreeNames(findNode(tree.roots, activeSource));
  }, [activeSource, tree]);

  if (!target) return null;

  const title =
    target.kind === "album"
      ? target.album.name
      : target.kind === "track"
        ? target.track.title
        : target.artist.name;
  const subtitleParts =
    target.kind === "album"
      ? [target.album.artist, `${target.trackCount} faixas`]
      : target.kind === "track"
        ? [target.track.artist, target.track.album]
        : [`${target.albumCount} álbuns`, "Edição em lote"];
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

  const handleCreate = async (nameRaw: string, parent: string | null, autoSelect: boolean) => {
    const name = nameRaw.trim();
    if (!name || treeBusy) return;
    setTreeBusy(true);
    setError(null);
    try {
      const resp = await setGenreParent(config, {
        genre: name,
        parent,
        propagate_to_files: false,
      });
      setTree(resp.tree);
      if (autoSelect && !selectedLeaves.some((g) => g.toLowerCase() === name.toLowerCase())) {
        setSelectedLeaves((prev) => [...prev, name]);
      }
      if (parent) {
        setExpanded((prev) => ({ ...prev, [parent.toLowerCase()]: true }));
      }
      setAddInput("");
      setAddingUnder(null);
      if (nameRaw === search) setSearch("");
      setNotice(parent ? `"${name}" criado em "${parent}".` : `"${name}" criado na raiz.`);
    } catch (err) {
      setError(err instanceof Error ? err.message : "Erro ao criar gênero.");
    } finally {
      setTreeBusy(false);
    }
  };

  const handleMove = async (genre: string, newParent: string | null) => {
    if (!tree || treeBusy) return;
    if (newParent && blockedTargets.has(newParent.toLowerCase())) return;
    setTreeBusy(true);
    setError(null);
    try {
      const resp = await setGenreParent(config, {
        genre,
        parent: newParent,
        propagate_to_files: propagateMove && tree.tag_editing_enabled,
      });
      setTree(resp.tree);
      setMovingGenre(null);
      setDraggingGenre(null);
      setDragOverTarget(null);
      if (newParent) {
        setExpanded((prev) => ({ ...prev, [newParent.toLowerCase()]: true }));
      }
      const n = resp.result?.updated_files ?? 0;
      setNotice(
        n > 0
          ? `"${genre}" movido (${n} faixas atualizadas).`
          : `"${genre}" movido na árvore.`,
      );
    } catch (err) {
      setError(err instanceof Error ? err.message : "Erro ao mover gênero.");
    } finally {
      setTreeBusy(false);
    }
  };

  const handleRename = async (from: string) => {
    const dest = renameInput.trim();
    if (!dest || dest === from || treeBusy) return;
    setTreeBusy(true);
    setError(null);
    try {
      const resp = await renameGenre(config, { from, to: dest, expand_ancestors: true });
      setTree(resp.tree);
      setSelectedLeaves((prev) =>
        prev.map((g) => (g.toLowerCase() === from.toLowerCase() ? dest : g)),
      );
      setRenamingGenre(null);
      setRenameInput("");
      setNotice(`Renomeado para "${dest}".`);
    } catch (err) {
      setError(err instanceof Error ? err.message : "Erro ao renomear.");
    } finally {
      setTreeBusy(false);
    }
  };

  const handleRemove = async (genre: string) => {
    if (!tree || treeBusy) return;
    setTreeBusy(true);
    setError(null);
    try {
      const resp = await removeGenre(config, {
        genre,
        remove_from_files: removeFromFiles && tree.tag_editing_enabled,
      });
      setTree(resp.tree);
      setSelectedLeaves((prev) => prev.filter((g) => g.toLowerCase() !== genre.toLowerCase()));
      setDeletingGenre(null);
      setNotice(`"${genre}" removido da árvore.`);
    } catch (err) {
      setError(err instanceof Error ? err.message : "Erro ao remover.");
    } finally {
      setTreeBusy(false);
    }
  };

  const handleSync = async () => {
    if (!tree || treeBusy) return;
    setTreeBusy(true);
    setError(null);
    try {
      const resp = await syncGenreHierarchy(config);
      setTree(resp.tree);
      const n = resp.result?.updated_files ?? 0;
      setNotice(n > 0 ? `Sincronizado em ${n} faixas.` : "Todas as faixas já estão sincronizadas.");
    } catch (err) {
      setError(err instanceof Error ? err.message : "Erro ao sincronizar.");
    } finally {
      setTreeBusy(false);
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
    const isOrganize = modalTab === "organize";
    const isBlocked = blockedTargets.has(node.name.toLowerCase());
    const isMovingThis = movingGenre?.toLowerCase() === node.name.toLowerCase();
    const isMoveTarget = isOrganize && Boolean(movingGenre) && !isBlocked;
    const isDropOver =
      isOrganize && dragOverTarget?.toLowerCase() === node.name.toLowerCase() && !isBlocked;
    const isAddingChild = addingUnder?.toLowerCase() === node.name.toLowerCase();
    const isRenamingThis = renamingGenre?.toLowerCase() === node.name.toLowerCase();
    const isDeletingThis = deletingGenre?.toLowerCase() === node.name.toLowerCase();

    return (
      <div key={node.name}>
        {isRenamingThis ? (
          <div
            className="my-1 flex items-center gap-1.5 rounded-[5px] border border-accent-border bg-surface p-1.5"
            style={{ marginLeft: `${8 + depth * 16}px` }}
          >
            <input
              type="text"
              autoFocus
              value={renameInput}
              onChange={(e) => setRenameInput(e.target.value)}
              onKeyDown={(e) => {
                if (e.key === "Enter") void handleRename(node.name);
                if (e.key === "Escape") setRenamingGenre(null);
              }}
              className="min-w-0 flex-1 rounded-[4px] border border-border bg-surface-elevated px-2 py-1 text-xs text-ink"
            />
            <button
              type="button"
              disabled={treeBusy || !renameInput.trim() || renameInput.trim() === node.name}
              onClick={() => void handleRename(node.name)}
              className="btn-press rounded-[4px] bg-accent px-2 py-1 text-xs font-semibold text-accent-ink disabled:opacity-40"
            >
              <Check className="h-3.5 w-3.5" />
            </button>
            <button
              type="button"
              onClick={() => setRenamingGenre(null)}
              className="btn-press rounded p-1 text-ink-muted hover:text-ink"
            >
              <X className="h-3.5 w-3.5" />
            </button>
          </div>
        ) : (
          <div
            draggable={isOrganize && !treeBusy}
            onDragStart={(e) => {
              if (!isOrganize) return;
              setDraggingGenre(node.name);
              e.dataTransfer.setData("text/plain", node.name);
            }}
            onDragEnd={() => {
              setDraggingGenre(null);
              setDragOverTarget(null);
            }}
            onDragOver={(e) => {
              if (!isOrganize || !draggingGenre || isBlocked) return;
              e.preventDefault();
              setDragOverTarget(node.name);
            }}
            onDragLeave={() => {
              if (dragOverTarget === node.name) setDragOverTarget(null);
            }}
            onDrop={(e) => {
              e.preventDefault();
              const src = draggingGenre || e.dataTransfer.getData("text/plain");
              if (isOrganize && src && !isBlocked) {
                void handleMove(src, node.name);
              }
            }}
            className={`group flex items-center gap-2 rounded-[5px] px-2 py-1.5 ${
              isMovingThis || isDropOver
                ? "border border-accent bg-accent-soft"
                : isMoveTarget
                  ? "cursor-pointer border border-dashed border-accent-border/60 hover:bg-accent-soft"
                  : isOrganize && isBlocked && movingGenre
                    ? "cursor-not-allowed opacity-40"
                    : "cursor-pointer hover:bg-surface-hover"
            }`}
            style={{ paddingLeft: `${8 + depth * 18}px` }}
            onClick={() => {
              if (isOrganize) {
                if (movingGenre && !isBlocked) {
                  void handleMove(movingGenre, node.name);
                }
                return;
              }
              toggleLeaf(node.name);
            }}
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
              <span className="w-4 shrink-0" />
            )}

            <span
              className={`min-w-0 flex-1 truncate text-sm ${
                !isOrganize && isSel
                  ? "font-semibold text-accent-strong"
                  : !isOrganize && isAuto
                    ? "text-ink-muted"
                    : "text-ink"
              }`}
            >
              {node.name}
            </span>

            {node.album_count > 0 && !isMoveTarget && (
              <span className="text-[11px] tabular-nums text-ink-subtle">{node.album_count}</span>
            )}

            {isOrganize ? (
              isMoveTarget ? (
                <span className="rounded-[3px] bg-accent-soft px-1.5 py-0.5 text-[10px] font-semibold whitespace-nowrap text-accent-strong">
                  Colocar aqui
                </span>
              ) : (
                <div className="flex items-center gap-0.5">
                  <button
                    type="button"
                    title={`Criar subgênero em ${node.name}`}
                    onClick={(e) => {
                      e.stopPropagation();
                      setExpanded((prev) => ({ ...prev, [node.name.toLowerCase()]: true }));
                      setAddingUnder(node.name);
                      setAddInput("");
                    }}
                    className="btn-press rounded p-1 text-ink-subtle hover:bg-surface hover:text-accent-strong"
                  >
                    <Plus className="h-3.5 w-3.5" />
                  </button>
                  <button
                    type="button"
                    title={`Mover ${node.name}`}
                    onClick={(e) => {
                      e.stopPropagation();
                      setMovingGenre(node.name);
                    }}
                    className="btn-press rounded p-1 text-ink-subtle hover:bg-surface hover:text-accent-strong"
                  >
                    <Move className="h-3 w-3" />
                  </button>
                  {depth > 0 && (
                    <button
                      type="button"
                      title={`Tornar ${node.name} raiz`}
                      onClick={(e) => {
                        e.stopPropagation();
                        void handleMove(node.name, null);
                      }}
                      className="btn-press rounded p-1 text-ink-subtle hover:bg-surface hover:text-ink"
                    >
                      <ArrowUpToLine className="h-3 w-3" />
                    </button>
                  )}
                  <button
                    type="button"
                    title={`Renomear ${node.name}`}
                    onClick={(e) => {
                      e.stopPropagation();
                      setRenamingGenre(node.name);
                      setRenameInput(node.name);
                    }}
                    className="btn-press rounded p-1 text-ink-subtle hover:bg-surface hover:text-ink"
                  >
                    <Pencil className="h-3 w-3" />
                  </button>
                  <button
                    type="button"
                    title={`Remover ${node.name}`}
                    onClick={(e) => {
                      e.stopPropagation();
                      setDeletingGenre(isDeletingThis ? null : node.name);
                    }}
                    className="btn-press rounded p-1 text-ink-subtle hover:bg-danger-soft hover:text-danger"
                  >
                    <Trash2 className="h-3 w-3" />
                  </button>
                </div>
              )
            ) : (
              <div className="flex items-center gap-1.5">
                <button
                  type="button"
                  title={`Criar subgênero em ${node.name}`}
                  onClick={(e) => {
                    e.stopPropagation();
                    setExpanded((prev) => ({ ...prev, [node.name.toLowerCase()]: true }));
                    setAddingUnder(node.name);
                    setAddInput("");
                  }}
                  className="btn-press hidden rounded p-0.5 text-ink-subtle group-hover:inline-flex hover:bg-surface hover:text-accent-strong"
                >
                  <Plus className="h-3.5 w-3.5" />
                </button>
                <span
                  className={`flex h-5 w-5 items-center justify-center rounded-[4px] border ${
                    isSel
                      ? "border-accent bg-accent text-accent-ink"
                      : isAuto
                        ? "border-accent-border bg-accent-soft text-accent-strong"
                        : "border-border bg-surface text-transparent"
                  }`}
                >
                  <Check className="h-3 w-3" />
                </span>
              </div>
            )}
          </div>
        )}

        {isDeletingThis && (
          <div
            className="my-1 flex flex-wrap items-center justify-between gap-2 rounded-[5px] border border-danger/40 bg-danger-soft p-2 text-xs"
            style={{ marginLeft: `${12 + depth * 18}px` }}
          >
            <label className="flex cursor-pointer items-center gap-1.5 text-[11px] text-ink">
              <input
                type="checkbox"
                checked={removeFromFiles}
                onChange={(e) => setRemoveFromFiles(e.target.checked)}
              />
              <span>Apagar das tags</span>
            </label>
            <div className="flex items-center gap-1.5">
              <button
                type="button"
                disabled={treeBusy}
                onClick={() => void handleRemove(node.name)}
                className="btn-press rounded-[4px] bg-danger px-2 py-0.5 text-[11px] font-semibold text-ink"
              >
                Remover
              </button>
              <button
                type="button"
                onClick={() => setDeletingGenre(null)}
                className="rounded-[4px] bg-surface px-2 py-0.5 text-[11px] text-ink-muted"
              >
                Cancelar
              </button>
            </div>
          </div>
        )}

        {isAddingChild && (
          <div
            className="my-1 flex items-center gap-1.5 rounded-[5px] border border-accent-border bg-surface p-1.5"
            style={{ marginLeft: `${12 + depth * 18}px` }}
          >
            <input
              type="text"
              autoFocus
              value={addInput}
              onChange={(e) => setAddInput(e.target.value)}
              onKeyDown={(e) => {
                if (e.key === "Enter") void handleCreate(addInput, node.name, !isOrganize);
                if (e.key === "Escape") setAddingUnder(null);
              }}
              placeholder={`Subgênero em ${node.name}…`}
              className="min-w-0 flex-1 rounded-[4px] border border-border bg-surface-elevated px-2 py-1 text-xs text-ink placeholder:text-ink-subtle"
            />
            <button
              type="button"
              disabled={treeBusy || !addInput.trim()}
              onClick={() => void handleCreate(addInput, node.name, !isOrganize)}
              className="btn-press rounded-[4px] bg-accent px-2.5 py-1 text-xs font-semibold text-accent-ink disabled:opacity-40"
            >
              Criar
            </button>
            <button
              type="button"
              onClick={() => setAddingUnder(null)}
              className="rounded p-1 text-ink-muted hover:text-ink"
            >
              <X className="h-3.5 w-3.5" />
            </button>
          </div>
        )}

        {hasKids && isExp && <div>{node.children.map((kid) => renderNode(kid, depth + 1))}</div>}
      </div>
    );
  };

  return (
    <div
      className="fixed inset-0 z-50 flex items-center justify-center bg-backdrop p-4"
      onClick={() => {
        if (!saving && !treeBusy) onClose();
      }}
    >
      <div
        className="flex max-h-[88vh] w-full max-w-xl flex-col gap-3.5 overflow-hidden rounded-[10px] bg-surface p-5"
        style={{ boxShadow: "var(--shadow-popover)" }}
        onClick={(e) => e.stopPropagation()}
      >
        <div className="flex items-center gap-3">
          {coverUrl ? (
            <img
              src={coverUrl}
              alt={title}
              className="h-12 w-12 shrink-0 rounded-[6px] object-cover"
            />
          ) : (
            <div className="flex h-12 w-12 shrink-0 items-center justify-center rounded-[6px] bg-surface-elevated text-ink-subtle">
              <Tag className="h-5 w-5" />
            </div>
          )}
          <div className="min-w-0 flex-1">
            <h2 className="truncate text-base font-bold text-ink">Gêneros e hierarquia</h2>
            <p className="truncate text-sm text-ink-muted">{title}</p>
            <div className="flex items-center gap-2 text-xs text-ink-subtle">
              <span>{subtitleParts[0]}</span>
              <span className="sarau-datum-sep" aria-hidden="true" />
              <span>{subtitleParts[1]}</span>
            </div>
          </div>
          <button
            type="button"
            disabled={saving}
            onClick={onClose}
            aria-label="Fechar"
            className="rounded-[6px] p-1.5 text-ink-muted hover:bg-surface-hover hover:text-ink"
          >
            <X className="h-4 w-4" />
          </button>
        </div>

        {/* 2-tab mode switch: Select tags vs Organize hierarchy directly */}
        <div className="grid grid-cols-2 gap-1 rounded-[7px] border border-border-subtle bg-surface-elevated p-1 text-xs font-semibold">
          <button
            type="button"
            onClick={() => {
              setModalTab("select");
              setMovingGenre(null);
            }}
            className={`flex items-center justify-center gap-1.5 rounded-[5px] py-1.5 ${
              modalTab === "select" ? "bg-accent text-accent-ink" : "text-ink-muted hover:text-ink"
            }`}
          >
            <Tag className="h-3.5 w-3.5" />
            <span>Selecionar tags</span>
          </button>
          <button
            type="button"
            onClick={() => setModalTab("organize")}
            className={`flex items-center justify-center gap-1.5 rounded-[5px] py-1.5 ${
              modalTab === "organize"
                ? "bg-accent text-accent-ink"
                : "text-ink-muted hover:text-ink"
            }`}
          >
            <FolderTree className="h-3.5 w-3.5" />
            <span>Organizar árvore</span>
          </button>
        </div>

        {tree && !tree.tag_editing_enabled && (
          <div className="rounded-[6px] border border-accent-border bg-accent-soft px-3 py-2 text-xs text-accent-strong">
            Edição direta de tags desabilitada: monte a pasta de músicas em SARAU_MUSIC_DIR.
          </div>
        )}

        {modalTab === "select" && target.kind === "artist" && (
          <div className="grid grid-cols-2 gap-1 rounded-[6px] bg-surface-elevated p-1 text-xs font-medium">
            {(["replace", "add"] as const).map((m) => (
              <button
                key={m}
                type="button"
                onClick={() => setArtistMode(m)}
                className={`rounded-[4px] py-1.5 ${
                  artistMode === m ? "bg-surface-active text-ink" : "text-ink-muted hover:text-ink"
                }`}
              >
                {m === "replace" ? "Substituir tags" : "Adicionar às atuais"}
              </button>
            ))}
          </div>
        )}

        {modalTab === "select" && (
          <div className="flex flex-col gap-2 rounded-[6px] border border-border-subtle bg-surface-elevated p-3">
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
                    className="inline-flex items-center gap-1 rounded-[4px] border border-accent-border bg-accent-soft px-2 py-0.5 text-xs font-semibold text-accent-strong hover:opacity-90"
                  >
                    <span>{g}</span>
                    <X className="h-3 w-3" />
                  </button>
                ))}
                {autoAncestors.map((anc) => (
                  <span
                    key={anc}
                    className="inline-flex items-center gap-1 rounded-[4px] border border-border-subtle bg-surface px-2 py-0.5 text-[11px] text-ink-muted"
                  >
                    <CornerDownRight className="h-3 w-3 text-ink-subtle" />
                    <span>{anc}</span>
                  </span>
                ))}
              </div>
            )}
          </div>
        )}

        {modalTab === "organize" && (movingGenre || draggingGenre) && (
          <div
            onDragOver={(e) => {
              if (!draggingGenre) return;
              e.preventDefault();
              setDragOverTarget("__ROOT__");
            }}
            onDrop={(e) => {
              e.preventDefault();
              const src = draggingGenre || e.dataTransfer.getData("text/plain");
              if (src) void handleMove(src, null);
            }}
            className="flex flex-wrap items-center justify-between gap-2 rounded-[6px] border border-accent bg-accent-soft p-2.5 text-xs"
          >
            <span className="font-semibold text-accent-strong">
              {movingGenre
                ? `Movendo "${movingGenre}": toque no novo pai abaixo`
                : `Solte aqui para tornar "${draggingGenre}" raiz`}
            </span>
            <div className="flex items-center gap-2">
              {movingGenre && (
                <>
                  <button
                    type="button"
                    disabled={treeBusy}
                    onClick={() => void handleMove(movingGenre, null)}
                    className="btn-press rounded-[4px] bg-accent px-2.5 py-1 text-[11px] font-semibold text-accent-ink"
                  >
                    Tornar raiz
                  </button>
                  <button
                    type="button"
                    onClick={() => setMovingGenre(null)}
                    className="text-[11px] text-ink-muted hover:text-ink"
                  >
                    Cancelar
                  </button>
                </>
              )}
            </div>
          </div>
        )}

        <div className="flex items-center gap-2">
          <div className="relative flex-1">
            <Search className="pointer-events-none absolute top-1/2 left-3 h-4 w-4 -translate-y-1/2 text-ink-subtle" />
            <input
              type="text"
              value={search}
              onChange={(e) => setSearch(e.target.value)}
              placeholder={
                modalTab === "organize"
                  ? "Filtrar árvore para organizar…"
                  : "Buscar ou criar gênero…"
              }
              className="w-full rounded-[6px] border border-border bg-surface-elevated py-2 pr-3 pl-9 text-sm text-ink placeholder:text-ink-subtle"
            />
          </div>
          {modalTab === "organize" && (
            <>
              <button
                type="button"
                onClick={() => {
                  setAddingUnder(addingUnder === "__ROOT__" ? null : "__ROOT__");
                  setAddInput("");
                }}
                className="btn-press inline-flex items-center gap-1 rounded-[6px] border border-border bg-surface-elevated px-2.5 py-2 text-xs font-medium whitespace-nowrap text-ink hover:border-accent-border"
              >
                <Plus className="h-3.5 w-3.5 text-accent" />
                <span>Raiz</span>
              </button>
              {tree?.tag_editing_enabled && (
                <button
                  type="button"
                  disabled={treeBusy}
                  onClick={() => void handleSync()}
                  title="Propagar gêneros pais nos arquivos"
                  className="btn-press rounded-[6px] border border-border bg-surface-elevated p-2 text-ink-muted hover:text-accent-strong"
                >
                  <RefreshCw className={`h-4 w-4 ${treeBusy ? "animate-spin" : ""}`} />
                </button>
              )}
            </>
          )}
        </div>

        {addingUnder === "__ROOT__" && (
          <div className="flex items-center gap-1.5 rounded-[6px] border border-accent-border bg-surface-elevated p-2">
            <input
              type="text"
              autoFocus
              value={addInput}
              onChange={(e) => setAddInput(e.target.value)}
              onKeyDown={(e) => {
                if (e.key === "Enter") void handleCreate(addInput, null, modalTab === "select");
                if (e.key === "Escape") setAddingUnder(null);
              }}
              placeholder="Novo gênero na raiz…"
              className="min-w-0 flex-1 rounded-[4px] border border-border bg-surface px-2.5 py-1.5 text-xs text-ink placeholder:text-ink-subtle"
            />
            <button
              type="button"
              disabled={treeBusy || !addInput.trim()}
              onClick={() => void handleCreate(addInput, null, modalTab === "select")}
              className="btn-press rounded-[4px] bg-accent px-3 py-1.5 text-xs font-semibold text-accent-ink disabled:opacity-40"
            >
              Criar
            </button>
            <button
              type="button"
              onClick={() => setAddingUnder(null)}
              className="rounded p-1 text-ink-muted hover:text-ink"
            >
              <X className="h-3.5 w-3.5" />
            </button>
          </div>
        )}

        {modalTab === "select" && search.trim().length >= 2 && !exactExists && tree && (
          <div className="flex items-center justify-between gap-2 rounded-[6px] border border-accent-border bg-accent-soft px-3 py-2 text-xs">
            <span className="truncate font-semibold text-ink">
              Criar "{search.trim()}" na raiz
            </span>
            <button
              type="button"
              disabled={treeBusy}
              onClick={() => void handleCreate(search, null, true)}
              className="btn-press inline-flex items-center gap-1 rounded-[4px] bg-accent px-3 py-1 font-semibold whitespace-nowrap text-accent-ink hover:bg-accent-strong"
            >
              {treeBusy ? <Loader2 className="h-3 w-3 animate-spin" /> : <Plus className="h-3 w-3" />}
              <span>Criar e marcar</span>
            </button>
          </div>
        )}

        {modalTab === "organize" && tree?.tag_editing_enabled && (
          <label className="flex cursor-pointer items-center gap-2 text-xs text-ink-muted">
            <input
              type="checkbox"
              checked={propagateMove}
              onChange={(e) => setPropagateMove(e.target.checked)}
            />
            <span>Atualizar tags nos arquivos automaticamente ao mover</span>
          </label>
        )}

        {notice && (
          <div className="rounded-[5px] bg-ok-soft px-3 py-1.5 text-xs font-medium text-ok">
            {notice}
          </div>
        )}

        <div className="min-h-0 flex-1 overflow-y-auto rounded-[6px] border border-border-subtle bg-surface-elevated p-2">
          {loading ? (
            <div className="flex items-center justify-center py-10 text-ink-muted">
              <Loader2 className="h-5 w-5 animate-spin text-accent" />
            </div>
          ) : (
            filteredRoots.map((root) => renderNode(root, 0))
          )}
        </div>

        {error && <p className="text-xs text-danger">{error}</p>}

        <div className="flex items-center justify-end gap-2 pt-1">
          <button
            type="button"
            disabled={saving}
            onClick={onClose}
            className="btn-press rounded-[6px] border border-border px-4 py-2 text-sm font-medium text-ink-muted hover:bg-surface-hover hover:text-ink"
          >
            {modalTab === "organize" ? "Fechar" : "Cancelar"}
          </button>
          {modalTab === "select" ? (
            <button
              type="button"
              disabled={saving || loading || !tree?.tag_editing_enabled}
              onClick={() => void handleSave()}
              className="btn-press inline-flex items-center gap-2 rounded-[6px] bg-accent px-5 py-2 text-sm font-semibold whitespace-nowrap text-accent-ink hover:bg-accent-strong disabled:opacity-45"
            >
              {saving ? (
                <Loader2 className="h-4 w-4 animate-spin" />
              ) : (
                <Check className="h-4 w-4" />
              )}
              <span>{saving ? "Gravando…" : "Salvar tags"}</span>
            </button>
          ) : (
            <button
              type="button"
              onClick={() => {
                setModalTab("select");
                setMovingGenre(null);
              }}
              className="btn-press rounded-[6px] bg-accent px-5 py-2 text-sm font-semibold whitespace-nowrap text-accent-ink hover:bg-accent-strong"
            >
              Voltar para tags
            </button>
          )}
        </div>
      </div>
    </div>
  );
}
