import { useEffect, useMemo, useState } from "react";
import {
  ChevronDown,
  ChevronRight,
  FolderTree,
  List,
  Loader2,
  Pencil,
  Plus,
  RefreshCw,
  Search,
  Shuffle,
  Trash2,
  X,
} from "lucide-react";
import type { Album, GenreHierarchyResponse, GenreTreeNode } from "../types/protocol";
import {
  getAlbumsByGenre,
  getGenreTree,
  getMix,
  removeGenre,
  renameGenre,
  setGenreParent,
  syncGenreHierarchy,
} from "../lib/api";
import { useSarauStore } from "../store/useSarauStore";
import { AlbumCard } from "../components/AlbumCard";
import { StateNotice } from "../components/StateNotice";

function findNode(nodes: GenreTreeNode[], name: string): GenreTreeNode | null {
  for (const n of nodes) {
    if (n.name.toLowerCase() === name.toLowerCase()) return n;
    const hit = findNode(n.children, name);
    if (hit) return hit;
  }
  return null;
}

function filterTree(nodes: GenreTreeNode[], q: string): GenreTreeNode[] {
  const query = q.trim().toLowerCase();
  if (!query) return nodes;
  const out: GenreTreeNode[] = [];
  for (const n of nodes) {
    const kids = filterTree(n.children, query);
    if (n.name.toLowerCase().includes(query) || kids.length > 0) {
      out.push({ ...n, children: kids });
    }
  }
  return out;
}

export function GenresView({ initialGenre }: { initialGenre?: string }) {
  const config = useSarauStore((s) => s.config);
  const navigate = useSarauStore((s) => s.navigate);
  const playTracks = useSarauStore((s) => s.playTracks);
  const sendCommand = useSarauStore((s) => s.sendCommand);

  const [tree, setTree] = useState<GenreHierarchyResponse | null>(null);
  const [albums, setAlbums] = useState<Album[]>([]);
  const [selectedGenre, setSelectedGenre] = useState<string | null>(initialGenre ?? null);
  const [loading, setLoading] = useState(true);
  const [albumsLoading, setAlbumsLoading] = useState(false);
  const [mode, setMode] = useState<"tree" | "list">("tree");
  const [search, setSearch] = useState("");
  const [expanded, setExpanded] = useState<Record<string, boolean>>({});
  const [mixing, setMixing] = useState<string | null>(null);
  const [notice, setNotice] = useState<string | null>(null);
  const [error, setError] = useState<string | null>(null);

  // Manager modal state
  const [managerGenre, setManagerGenre] = useState<string | null>(null);
  const [managerOpen, setManagerOpen] = useState(false);
  const [newName, setNewName] = useState("");
  const [newParent, setNewParent] = useState("");
  const [moveParent, setMoveParent] = useState("");
  const [propagateMove, setPropagateMove] = useState(true);
  const [renameTo, setRenameTo] = useState("");
  const [removeFromFiles, setRemoveFromFiles] = useState(true);
  const [busy, setBusy] = useState(false);

  useEffect(() => {
    setSelectedGenre(initialGenre ?? null);
  }, [initialGenre]);

  useEffect(() => {
    let cancelled = false;
    setLoading(true);
    getGenreTree(config)
      .then((resp) => {
        if (cancelled) return;
        setTree(resp);
        setExpanded((prev) => {
          if (Object.keys(prev).length > 0) return prev;
          const next: Record<string, boolean> = {};
          resp.roots.slice(0, 3).forEach((r) => {
            next[r.name.toLowerCase()] = true;
          });
          return next;
        });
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
  }, [config]);

  useEffect(() => {
    if (!selectedGenre) {
      setAlbums([]);
      return;
    }
    let cancelled = false;
    setAlbumsLoading(true);
    getAlbumsByGenre(config, selectedGenre, 180, true)
      .then((list) => {
        if (!cancelled) {
          setAlbums(list);
          setAlbumsLoading(false);
        }
      })
      .catch(() => {
        if (!cancelled) setAlbumsLoading(false);
      });
    return () => {
      cancelled = true;
    };
  }, [config, selectedGenre]);

  const filteredRoots = useMemo(() => filterTree(tree?.roots ?? [], search), [search, tree?.roots]);
  const filteredFlat = useMemo(() => {
    const q = search.trim().toLowerCase();
    const list = tree?.flat ?? [];
    return q ? list.filter((g) => g.name.toLowerCase().includes(q)) : list;
  }, [search, tree?.flat]);

  const selectedMeta = useMemo(
    () => (selectedGenre ? tree?.flat.find((g) => g.name.toLowerCase() === selectedGenre.toLowerCase()) ?? null : null),
    [selectedGenre, tree?.flat],
  );
  const selectedNode = useMemo(
    () => (selectedGenre && tree ? findNode(tree.roots, selectedGenre) : null),
    [selectedGenre, tree],
  );

  const openManager = (genre?: string | null) => {
    const target = genre ?? selectedGenre ?? tree?.flat[0]?.name ?? null;
    setManagerGenre(target);
    const meta = target ? tree?.flat.find((g) => g.name.toLowerCase() === target.toLowerCase()) : null;
    setMoveParent(meta?.parent ?? "");
    setRenameTo(target ?? "");
    setNewParent(target ?? "");
    setManagerOpen(true);
  };

  const playGenreMix = async (genre: string, mixMode: "albums" | "tracks") => {
    setMixing(`${genre}:${mixMode}`);
    try {
      const mix = await getMix(config, { kind: "genre", mode: mixMode, genre, size: 40 });
      if (mix.tracks.length > 0) {
        if (mixMode === "albums") sendCommand({ action: "set_shuffle", enabled: false });
        playTracks(mix.tracks, 0);
      }
    } finally {
      setMixing(null);
    }
  };

  if (loading) return <StateNotice kind="loading" message="Carregando árvore de gêneros..." />;
  if (error && !tree) return <StateNotice kind="error" title="Erro" message={error} />;

  const renderBranch = (node: GenreTreeNode, depth: number) => {
    const hasKids = node.children.length > 0;
    const isExp = Boolean(search.trim()) || Boolean(expanded[node.name.toLowerCase()]);
    const isActive = selectedGenre?.toLowerCase() === node.name.toLowerCase();

    return (
      <div key={node.name}>
        <div
          className={`group flex cursor-pointer items-center gap-2 rounded-lg px-2 py-1.5 text-sm ${
            isActive ? "bg-accent/18 text-accent-strong" : "text-ink hover:bg-surface-hover"
          }`}
          style={{ paddingLeft: `${8 + depth * 16}px` }}
          onClick={() => navigate({ name: "genre", genre: node.name })}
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
          <span className={`min-w-0 flex-1 truncate ${depth === 0 ? "font-semibold" : ""}`}>
            {node.name}
          </span>
          <span className="text-[11px] tabular-nums text-ink-subtle">{node.album_count}</span>
          <button
            type="button"
            onClick={(e) => {
              e.stopPropagation();
              openManager(node.name);
            }}
            title="Organizar gênero"
            className="hidden rounded p-1 text-ink-subtle hover:bg-surface hover:text-ink group-hover:inline-flex"
          >
            <Pencil className="h-3 w-3" />
          </button>
        </div>
        {hasKids && isExp && <div>{node.children.map((kid) => renderBranch(kid, depth + 1))}</div>}
      </div>
    );
  };

  return (
    <div className="flex flex-col gap-6 pb-10">
      <div className="flex flex-wrap items-center justify-between gap-3">
        <div>
          <h1 className="text-2xl font-bold tracking-tight text-ink">Gêneros</h1>
          <p className="text-sm text-ink-muted">
            {tree?.flat.length ?? 0} gêneros organizados em árvore hierárquica
          </p>
        </div>
        <button
          type="button"
          onClick={() => openManager(selectedGenre)}
          className="btn-press inline-flex items-center gap-2 rounded-full bg-surface-elevated px-4 py-2 text-sm font-medium text-ink hover:bg-surface-hover"
        >
          <FolderTree className="h-4 w-4 text-accent" />
          <span>Organizar árvore</span>
        </button>
      </div>

      {notice && (
        <div
          onClick={() => setNotice(null)}
          className="cursor-pointer rounded-xl bg-emerald-500/12 px-4 py-2.5 text-sm text-emerald-300"
        >
          {notice}
        </div>
      )}

      <div className="grid gap-6 lg:grid-cols-[310px_minmax(0,1fr)]">
        {/* Tree / List Sidebar */}
        <aside className="flex max-h-[72vh] flex-col gap-3 rounded-2xl bg-surface p-3.5">
          <div className="flex items-center gap-1 rounded-xl bg-surface-elevated p-1 text-xs font-medium">
            <button
              type="button"
              onClick={() => setMode("tree")}
              className={`flex flex-1 items-center justify-center gap-1.5 rounded-lg py-1.5 ${
                mode === "tree" ? "bg-accent/18 text-accent-strong" : "text-ink-muted hover:text-ink"
              }`}
            >
              <FolderTree className="h-3.5 w-3.5" />
              <span>Árvore</span>
            </button>
            <button
              type="button"
              onClick={() => setMode("list")}
              className={`flex flex-1 items-center justify-center gap-1.5 rounded-lg py-1.5 ${
                mode === "list" ? "bg-accent/18 text-accent-strong" : "text-ink-muted hover:text-ink"
              }`}
            >
              <List className="h-3.5 w-3.5" />
              <span>Lista</span>
            </button>
          </div>
          <div className="relative">
            <Search className="pointer-events-none absolute top-1/2 left-3 h-3.5 w-3.5 -translate-y-1/2 text-ink-subtle" />
            <input
              type="text"
              value={search}
              onChange={(e) => setSearch(e.target.value)}
              placeholder="Filtrar gêneros..."
              className="w-full rounded-xl bg-surface-elevated py-2 pr-3 pl-8 text-xs text-ink placeholder:text-ink-subtle focus:outline-none focus:ring-1 focus:ring-accent"
            />
          </div>
          <div className="flex-1 overflow-y-auto pr-1">
            {mode === "tree"
              ? filteredRoots.map((r) => renderBranch(r, 0))
              : filteredFlat.map((g) => {
                  const isActive = selectedGenre?.toLowerCase() === g.name.toLowerCase();
                  return (
                    <button
                      key={g.name}
                      type="button"
                      onClick={() => navigate({ name: "genre", genre: g.name })}
                      className={`flex w-full items-center justify-between gap-2 rounded-lg px-2.5 py-2 text-left text-sm ${
                        isActive ? "bg-accent/18 text-accent-strong" : "text-ink hover:bg-surface-hover"
                      }`}
                    >
                      <div className="min-w-0 flex-1">
                        <div className="truncate font-medium">{g.name}</div>
                        {g.ancestors.length > 0 && (
                          <div className="truncate text-[11px] text-ink-subtle">
                            {g.ancestors.join(" › ")}
                          </div>
                        )}
                      </div>
                      <span className="text-[11px] tabular-nums text-ink-subtle">{g.album_count}</span>
                    </button>
                  );
                })}
          </div>
        </aside>

        {/* Detail Pane */}
        <section className="flex min-w-0 flex-col gap-5">
          {!selectedGenre ? (
            <div className="grid gap-3 sm:grid-cols-2 xl:grid-cols-3">
              {(tree?.roots ?? []).map((root) => (
                <div
                  key={root.name}
                  onClick={() => navigate({ name: "genre", genre: root.name })}
                  className="flex cursor-pointer flex-col gap-2 rounded-2xl bg-surface p-4 hover:bg-surface-hover"
                >
                  <div className="flex items-center justify-between gap-2">
                    <span className="truncate text-base font-bold text-ink">{root.name}</span>
                    {root.children.length > 0 && (
                      <span className="rounded-full bg-accent/14 px-2 py-0.5 text-[10px] font-semibold text-accent-strong">
                        {root.children.length} sub
                      </span>
                    )}
                  </div>
                  <span className="text-xs tabular-nums text-ink-muted">
                    {root.album_count} álbuns · {root.song_count} faixas
                  </span>
                  {root.children.length > 0 && (
                    <div className="mt-1 flex flex-wrap gap-1.5">
                      {root.children.slice(0, 4).map((kid) => (
                        <span
                          key={kid.name}
                          onClick={(e) => {
                            e.stopPropagation();
                            navigate({ name: "genre", genre: kid.name });
                          }}
                          className="rounded-full bg-surface-elevated px-2.5 py-0.5 text-[11px] text-ink-muted hover:text-ink"
                        >
                          {kid.name}
                        </span>
                      ))}
                    </div>
                  )}
                </div>
              ))}
            </div>
          ) : (
            <>
              <div className="flex flex-col gap-3 rounded-2xl bg-surface p-5">
                {selectedMeta && selectedMeta.ancestors.length > 0 && (
                  <div className="flex flex-wrap items-center gap-1.5 text-xs">
                    {selectedMeta.ancestors.map((anc) => (
                      <span key={anc} className="inline-flex items-center gap-1.5">
                        <button
                          type="button"
                          onClick={() => navigate({ name: "genre", genre: anc })}
                          className="font-medium text-accent-strong hover:underline"
                        >
                          {anc}
                        </button>
                        <span className="text-ink-subtle">›</span>
                      </span>
                    ))}
                    <span className="text-ink-muted">{selectedGenre}</span>
                  </div>
                )}
                <div className="flex flex-wrap items-center justify-between gap-3">
                  <div>
                    <h2 className="text-2xl font-bold text-ink">{selectedGenre}</h2>
                    <p className="text-sm tabular-nums text-ink-muted">
                      {albums.length} álbuns (incluindo subgêneros)
                    </p>
                  </div>
                  <div className="flex flex-wrap items-center gap-2">
                    <button
                      type="button"
                      disabled={Boolean(mixing)}
                      onClick={() => playGenreMix(selectedGenre, "albums")}
                      className="btn-press inline-flex items-center gap-2 rounded-full bg-accent px-4 py-2 text-xs font-semibold text-accent-ink hover:bg-accent-strong"
                    >
                      <Shuffle className="h-3.5 w-3.5" />
                      <span>Mix · Álbuns</span>
                    </button>
                    <button
                      type="button"
                      disabled={Boolean(mixing)}
                      onClick={() => playGenreMix(selectedGenre, "tracks")}
                      className="btn-press inline-flex items-center gap-2 rounded-full bg-surface-elevated px-4 py-2 text-xs font-semibold text-ink hover:bg-surface-hover"
                    >
                      <Shuffle className="h-3.5 w-3.5 text-accent" />
                      <span>Mix · Faixas</span>
                    </button>
                    <button
                      type="button"
                      onClick={() => openManager(selectedGenre)}
                      className="btn-press inline-flex items-center gap-1.5 rounded-full bg-surface-elevated px-3.5 py-2 text-xs font-medium text-ink-muted hover:text-ink"
                    >
                      <Pencil className="h-3.5 w-3.5" />
                      <span>Editar</span>
                    </button>
                  </div>
                </div>
                {selectedNode && selectedNode.children.length > 0 && (
                  <div className="flex flex-wrap gap-2 pt-1">
                    {selectedNode.children.map((kid) => (
                      <button
                        key={kid.name}
                        type="button"
                        onClick={() => navigate({ name: "genre", genre: kid.name })}
                        className="inline-flex items-center gap-1.5 rounded-full bg-surface-elevated px-3 py-1 text-xs text-ink hover:bg-surface-hover"
                      >
                        <span>{kid.name}</span>
                        <span className="tabular-nums text-ink-subtle">{kid.album_count}</span>
                      </button>
                    ))}
                  </div>
                )}
              </div>

              {albumsLoading ? (
                <StateNotice kind="loading" message="Carregando álbuns..." />
              ) : albums.length === 0 ? (
                <StateNotice kind="empty" message="Nenhum álbum neste gênero ainda." />
              ) : (
                <div className="grid grid-cols-2 gap-4 sm:grid-cols-3 xl:grid-cols-4">
                  {albums.map((alb) => (
                    <AlbumCard key={alb.id} album={alb} />
                  ))}
                </div>
              )}
            </>
          )}
        </section>
      </div>

      {managerOpen && tree && (
        <div
          className="fixed inset-0 z-50 flex items-center justify-center bg-black/65 p-4 backdrop-blur-sm"
          onClick={() => {
            if (!busy) setManagerOpen(false);
          }}
        >
          <div
            className="flex max-h-[88vh] w-full max-w-lg flex-col gap-4 overflow-y-auto rounded-2xl border border-border-subtle bg-surface p-5 shadow-2xl"
            onClick={(e) => e.stopPropagation()}
          >
            <div className="flex items-center justify-between">
              <div className="flex items-center gap-2">
                <FolderTree className="h-5 w-5 text-accent" />
                <h2 className="text-base font-bold text-ink">Organizar árvore de gêneros</h2>
              </div>
              <button
                type="button"
                onClick={() => setManagerOpen(false)}
                className="rounded-lg p-1.5 text-ink-muted hover:bg-surface-hover hover:text-ink"
              >
                <X className="h-4 w-4" />
              </button>
            </div>

            {/* Create */}
            <div className="flex flex-col gap-2.5 rounded-xl bg-surface-elevated p-3.5">
              <span className="text-xs font-semibold text-ink">Novo gênero / subgênero</span>
              <input
                type="text"
                value={newName}
                onChange={(e) => setNewName(e.target.value)}
                placeholder="Ex: Shoegaze, Bossa Nova..."
                className="rounded-lg bg-surface px-3 py-2 text-sm text-ink placeholder:text-ink-subtle focus:outline-none focus:ring-1 focus:ring-accent"
              />
              <div className="flex items-center gap-2">
                <select
                  value={newParent}
                  onChange={(e) => setNewParent(e.target.value)}
                  className="min-w-0 flex-1 rounded-lg bg-surface px-2.5 py-2 text-xs text-ink"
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
                  disabled={busy || !newName.trim()}
                  onClick={async () => {
                    setBusy(true);
                    try {
                      const created = newName.trim();
                      const resp = await setGenreParent(config, {
                        genre: created,
                        parent: newParent || null,
                        propagate_to_files: false,
                      });
                      setTree(resp.tree);
                      setNewName("");
                      setManagerGenre(created);
                      setNotice(`Gênero "${created}" adicionado à árvore.`);
                    } catch (err) {
                      setError(err instanceof Error ? err.message : "Erro ao criar gênero.");
                    } finally {
                      setBusy(false);
                    }
                  }}
                  className="inline-flex items-center gap-1 rounded-full bg-accent px-4 py-2 text-xs font-semibold text-accent-ink disabled:opacity-50"
                >
                  <Plus className="h-3.5 w-3.5" />
                  <span>Criar</span>
                </button>
              </div>
            </div>

            {/* Edit existing */}
            {tree.flat.length > 0 && (
              <div className="flex flex-col gap-3 rounded-xl bg-surface-elevated p-3.5">
                <span className="text-xs font-semibold text-ink">Editar gênero existente</span>
                <select
                  value={managerGenre ?? ""}
                  onChange={(e) => {
                    const name = e.target.value;
                    setManagerGenre(name);
                    const meta = tree.flat.find((g) => g.name === name);
                    setMoveParent(meta?.parent ?? "");
                    setRenameTo(name);
                  }}
                  className="rounded-lg bg-surface px-3 py-2 text-sm text-ink"
                >
                  {tree.flat.map((g) => (
                    <option key={g.name} value={g.name}>
                      {g.name} ({g.album_count})
                    </option>
                  ))}
                </select>

                <div className="flex items-center gap-2">
                  <select
                    value={moveParent}
                    onChange={(e) => setMoveParent(e.target.value)}
                    className="min-w-0 flex-1 rounded-lg bg-surface px-2.5 py-2 text-xs text-ink"
                  >
                    <option value="">Mover para: Raiz (principal)</option>
                    {tree.flat
                      .filter((g) => g.name !== managerGenre)
                      .map((g) => (
                        <option key={g.name} value={g.name}>
                          Mover para: {g.name}
                        </option>
                      ))}
                  </select>
                  <button
                    type="button"
                    disabled={busy || !managerGenre}
                    onClick={async () => {
                      if (!managerGenre) return;
                      setBusy(true);
                      try {
                        const resp = await setGenreParent(config, {
                          genre: managerGenre,
                          parent: moveParent || null,
                          propagate_to_files: propagateMove && tree.tag_editing_enabled,
                        });
                        setTree(resp.tree);
                        const n = resp.result?.updated_files ?? 0;
                        setNotice(n > 0 ? `Movido! ${n} faixas atualizadas no disco.` : "Hierarquia atualizada.");
                      } catch (err) {
                        setError(err instanceof Error ? err.message : "Erro ao mover gênero.");
                      } finally {
                        setBusy(false);
                      }
                    }}
                    className="rounded-full bg-accent/20 px-4 py-2 text-xs font-semibold text-accent-strong"
                  >
                    Aplicar
                  </button>
                </div>

                {tree.tag_editing_enabled && (
                  <label className="flex items-center gap-2 text-xs text-ink-muted">
                    <input
                      type="checkbox"
                      checked={propagateMove}
                      onChange={(e) => setPropagateMove(e.target.checked)}
                    />
                    <span>Atualizar tags nos arquivos ao mover</span>
                  </label>
                )}

                <div className="flex items-center gap-2">
                  <input
                    type="text"
                    value={renameTo}
                    onChange={(e) => setRenameTo(e.target.value)}
                    placeholder="Renomear ou mesclar com..."
                    className="min-w-0 flex-1 rounded-lg bg-surface px-3 py-2 text-xs text-ink"
                  />
                  <button
                    type="button"
                    disabled={busy || !managerGenre || !renameTo.trim() || renameTo.trim() === managerGenre}
                    onClick={async () => {
                      if (!managerGenre) return;
                      setBusy(true);
                      try {
                        const dest = renameTo.trim();
                        const resp = await renameGenre(config, {
                          from: managerGenre,
                          to: dest,
                          expand_ancestors: true,
                        });
                        setTree(resp.tree);
                        setManagerGenre(dest);
                        if (selectedGenre === managerGenre) {
                          navigate({ name: "genre", genre: dest });
                        }
                        setNotice(`Renomeado para "${dest}" (${resp.result?.updated_files ?? 0} faixas).`);
                      } catch (err) {
                        setError(err instanceof Error ? err.message : "Erro ao renomear.");
                      } finally {
                        setBusy(false);
                      }
                    }}
                    className="rounded-full bg-surface px-3.5 py-2 text-xs font-semibold text-ink hover:bg-surface-hover disabled:opacity-50"
                  >
                    Renomear
                  </button>
                </div>

                <div className="flex items-center justify-between gap-2 pt-1">
                  <label className="flex items-center gap-2 text-xs text-ink-muted">
                    <input
                      type="checkbox"
                      checked={removeFromFiles}
                      onChange={(e) => setRemoveFromFiles(e.target.checked)}
                    />
                    <span>Apagar também das tags dos arquivos</span>
                  </label>
                  <button
                    type="button"
                    disabled={busy || !managerGenre}
                    onClick={async () => {
                      if (!managerGenre) return;
                      setBusy(true);
                      try {
                        const removing = managerGenre;
                        const resp = await removeGenre(config, {
                          genre: removing,
                          remove_from_files: removeFromFiles && tree.tag_editing_enabled,
                        });
                        setTree(resp.tree);
                        if (selectedGenre === removing) navigate({ name: "genres" });
                        setManagerGenre(resp.tree.flat[0]?.name ?? null);
                        setNotice(`"${removing}" removido (${resp.result?.updated_files ?? 0} faixas).`);
                      } catch (err) {
                        setError(err instanceof Error ? err.message : "Erro ao remover.");
                      } finally {
                        setBusy(false);
                      }
                    }}
                    className="inline-flex items-center gap-1 text-xs font-semibold text-red-400 hover:underline"
                  >
                    <Trash2 className="h-3.5 w-3.5" />
                    <span>Remover</span>
                  </button>
                </div>
              </div>
            )}

            {tree.tag_editing_enabled && (
              <button
                type="button"
                disabled={busy}
                onClick={async () => {
                  setBusy(true);
                  try {
                    const resp = await syncGenreHierarchy(config);
                    setTree(resp.tree);
                    const n = resp.result?.updated_files ?? 0;
                    setNotice(n > 0 ? `Árvore sincronizada em ${n} faixas.` : "Todas as faixas já estão sincronizadas.");
                  } catch (err) {
                    setError(err instanceof Error ? err.message : "Erro ao sincronizar.");
                  } finally {
                    setBusy(false);
                  }
                }}
                className="inline-flex w-full items-center justify-center gap-2 rounded-xl bg-surface-elevated py-2.5 text-xs font-semibold text-ink hover:bg-surface-hover"
              >
                {busy ? <Loader2 className="h-4 w-4 animate-spin" /> : <RefreshCw className="h-4 w-4 text-accent" />}
                <span>Propagar gêneros pais nos arquivos</span>
              </button>
            )}

            {error && <p className="text-xs text-red-400">{error}</p>}
          </div>
        </div>
      )}
    </div>
  );
}
