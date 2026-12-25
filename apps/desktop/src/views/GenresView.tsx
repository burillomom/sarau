import { useEffect, useMemo, useState } from "react";
import {
  ArrowUpToLine,
  Check,
  ChevronDown,
  ChevronRight,
  FolderTree,
  GripVertical,
  HardDrive,
  List,
  Loader2,
  Move,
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
  const ipodGenres = useSarauStore((s) => s.ipodSelection.genres);
  const toggleIpodGenre = useSarauStore((s) => s.toggleIpodGenre);

  const [tree, setTree] = useState<GenreHierarchyResponse | null>(null);
  const [albums, setAlbums] = useState<Album[]>([]);
  const [selectedGenre, setSelectedGenre] = useState<string | null>(initialGenre ?? null);
  const [loading, setLoading] = useState(true);
  const [albumsLoading, setAlbumsLoading] = useState(false);
  const [mode, setMode] = useState<"tree" | "list">("tree");
  const [editMode, setEditMode] = useState(false);
  const [search, setSearch] = useState("");
  const [expanded, setExpanded] = useState<Record<string, boolean>>({});
  const [mixing, setMixing] = useState<string | null>(null);
  const [notice, setNotice] = useState<string | null>(null);
  const [error, setError] = useState<string | null>(null);
  const [busy, setBusy] = useState(false);

  // Direct visual tree editing state
  const [movingGenre, setMovingGenre] = useState<string | null>(null);
  const [draggingGenre, setDraggingGenre] = useState<string | null>(null);
  const [dragOverTarget, setDragOverTarget] = useState<string | null>(null);
  const [propagateMove, setPropagateMove] = useState(true);

  // Inline create (null = closed, "__ROOT__" = root genre, otherwise parent genre name)
  const [addingUnder, setAddingUnder] = useState<string | null>(null);
  const [addInput, setAddInput] = useState("");

  // Inline rename / merge
  const [renamingGenre, setRenamingGenre] = useState<string | null>(null);
  const [renameInput, setRenameInput] = useState("");

  // Inline delete confirm
  const [deletingGenre, setDeletingGenre] = useState<string | null>(null);
  const [removeFromFiles, setRemoveFromFiles] = useState(true);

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
    () =>
      selectedGenre
        ? (tree?.flat.find((g) => g.name.toLowerCase() === selectedGenre.toLowerCase()) ?? null)
        : null,
    [selectedGenre, tree?.flat],
  );
  const selectedNode = useMemo(
    () => (selectedGenre && tree ? findNode(tree.roots, selectedGenre) : null),
    [selectedGenre, tree],
  );

  const activeSource = movingGenre ?? draggingGenre;
  const blockedTargets = useMemo(() => {
    if (!activeSource || !tree) return new Set<string>();
    return collectSubtreeNames(findNode(tree.roots, activeSource));
  }, [activeSource, tree]);

  const reloadSelectedAlbums = (genre: string | null) => {
    if (!genre) return;
    getAlbumsByGenre(config, genre, 180, true)
      .then(setAlbums)
      .catch(() => {});
  };

  const handleMove = async (genre: string, newParent: string | null) => {
    if (!tree || busy) return;
    if (newParent && blockedTargets.has(newParent.toLowerCase())) return;
    setBusy(true);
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
      const destLabel = newParent ? `para dentro de "${newParent}"` : "para o nível raiz";
      setNotice(
        n > 0
          ? `"${genre}" movido ${destLabel} (${n} faixas atualizadas no disco).`
          : `"${genre}" movido ${destLabel}.`,
      );
      reloadSelectedAlbums(selectedGenre);
    } catch (err) {
      setError(err instanceof Error ? err.message : "Erro ao mover gênero.");
    } finally {
      setBusy(false);
    }
  };

  const handleCreate = async (parent: string | null) => {
    const created = addInput.trim();
    if (!created || busy) return;
    setBusy(true);
    setError(null);
    try {
      const resp = await setGenreParent(config, {
        genre: created,
        parent,
        propagate_to_files: false,
      });
      setTree(resp.tree);
      if (parent) {
        setExpanded((prev) => ({ ...prev, [parent.toLowerCase()]: true }));
      }
      setAddInput("");
      setAddingUnder(null);
      setNotice(
        parent ? `Subgênero "${created}" criado em "${parent}".` : `Gênero "${created}" criado na raiz.`,
      );
    } catch (err) {
      setError(err instanceof Error ? err.message : "Erro ao criar gênero.");
    } finally {
      setBusy(false);
    }
  };

  const handleRename = async (from: string) => {
    const dest = renameInput.trim();
    if (!dest || dest === from || busy) return;
    setBusy(true);
    setError(null);
    try {
      const resp = await renameGenre(config, {
        from,
        to: dest,
        expand_ancestors: true,
      });
      setTree(resp.tree);
      setRenamingGenre(null);
      setRenameInput("");
      if (selectedGenre?.toLowerCase() === from.toLowerCase()) {
        navigate({ name: "genre", genre: dest });
      }
      const n = resp.result?.updated_files ?? 0;
      setNotice(
        n > 0
          ? `"${from}" renomeado para "${dest}" (${n} faixas atualizadas).`
          : `"${from}" renomeado para "${dest}".`,
      );
      reloadSelectedAlbums(selectedGenre?.toLowerCase() === from.toLowerCase() ? dest : selectedGenre);
    } catch (err) {
      setError(err instanceof Error ? err.message : "Erro ao renomear gênero.");
    } finally {
      setBusy(false);
    }
  };

  const handleRemove = async (genre: string) => {
    if (!tree || busy) return;
    setBusy(true);
    setError(null);
    try {
      const resp = await removeGenre(config, {
        genre,
        remove_from_files: removeFromFiles && tree.tag_editing_enabled,
      });
      setTree(resp.tree);
      setDeletingGenre(null);
      if (selectedGenre?.toLowerCase() === genre.toLowerCase()) {
        navigate({ name: "genres" });
      }
      const n = resp.result?.updated_files ?? 0;
      setNotice(n > 0 ? `"${genre}" removido de ${n} faixas.` : `"${genre}" removido da árvore.`);
    } catch (err) {
      setError(err instanceof Error ? err.message : "Erro ao remover gênero.");
    } finally {
      setBusy(false);
    }
  };

  const handleSync = async () => {
    if (!tree || busy) return;
    setBusy(true);
    setError(null);
    try {
      const resp = await syncGenreHierarchy(config);
      setTree(resp.tree);
      const n = resp.result?.updated_files ?? 0;
      setNotice(
        n > 0 ? `Árvore sincronizada em ${n} faixas no disco.` : "Todas as faixas já estão sincronizadas.",
      );
      reloadSelectedAlbums(selectedGenre);
    } catch (err) {
      setError(err instanceof Error ? err.message : "Erro ao sincronizar tags.");
    } finally {
      setBusy(false);
    }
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

  if (loading) return <StateNotice kind="loading" message="Carregando árvore de gêneros…" />;
  if (error && !tree) return <StateNotice kind="error" title="Erro" message={error} />;

  const mergeMatch =
    renamingGenre && renameInput.trim()
      ? tree?.flat.find(
          (g) =>
            g.name.toLowerCase() === renameInput.trim().toLowerCase() &&
            g.name.toLowerCase() !== renamingGenre.toLowerCase(),
        )
      : null;

  const renderBranch = (node: GenreTreeNode, depth: number) => {
    const hasKids = node.children.length > 0;
    const isExp = Boolean(search.trim()) || Boolean(expanded[node.name.toLowerCase()]);
    const isActive = selectedGenre?.toLowerCase() === node.name.toLowerCase();
    const isMovingThis = movingGenre?.toLowerCase() === node.name.toLowerCase();
    const isBlocked = blockedTargets.has(node.name.toLowerCase());
    const isMoveTarget = Boolean(movingGenre) && !isBlocked;
    const isDropOver = dragOverTarget?.toLowerCase() === node.name.toLowerCase() && !isBlocked;
    const isRenamingThis = renamingGenre?.toLowerCase() === node.name.toLowerCase();
    const isDeletingThis = deletingGenre?.toLowerCase() === node.name.toLowerCase();
    const isAddingChild = addingUnder?.toLowerCase() === node.name.toLowerCase();

    return (
      <div key={node.name}>
        {isRenamingThis ? (
          <div
            className="my-1 flex flex-col gap-1.5 rounded-[6px] border border-accent-border bg-surface-elevated p-2"
            style={{ marginLeft: `${depth * 14}px` }}
          >
            <div className="flex items-center gap-1.5">
              <input
                type="text"
                autoFocus
                value={renameInput}
                onChange={(e) => setRenameInput(e.target.value)}
                onKeyDown={(e) => {
                  if (e.key === "Enter") void handleRename(node.name);
                  if (e.key === "Escape") setRenamingGenre(null);
                }}
                className="min-w-0 flex-1 rounded-[4px] border border-border bg-surface px-2 py-1 text-xs text-ink"
              />
              <button
                type="button"
                disabled={busy || !renameInput.trim() || renameInput.trim() === node.name}
                onClick={() => void handleRename(node.name)}
                aria-label="Salvar novo nome"
                className="btn-press rounded-[4px] bg-accent px-2 py-1 text-xs font-semibold text-accent-ink disabled:opacity-40"
              >
                <Check className="h-3.5 w-3.5" />
              </button>
              <button
                type="button"
                onClick={() => setRenamingGenre(null)}
                aria-label="Cancelar renomeação"
                className="btn-press rounded-[4px] p-1 text-ink-muted hover:text-ink"
              >
                <X className="h-3.5 w-3.5" />
              </button>
            </div>
            {mergeMatch && (
              <span className="text-[11px] text-accent-strong">
                Mesclar com "{mergeMatch.name}" e atualizar tags
              </span>
            )}
          </div>
        ) : (
          <div
            draggable={editMode && !busy}
            onDragStart={(e) => {
              if (!editMode) return;
              setDraggingGenre(node.name);
              e.dataTransfer.setData("text/plain", node.name);
              e.dataTransfer.effectAllowed = "move";
            }}
            onDragEnd={() => {
              setDraggingGenre(null);
              setDragOverTarget(null);
            }}
            onDragOver={(e) => {
              if (!draggingGenre || isBlocked) return;
              e.preventDefault();
              e.dataTransfer.dropEffect = "move";
              setDragOverTarget(node.name);
            }}
            onDragLeave={() => {
              if (dragOverTarget === node.name) setDragOverTarget(null);
            }}
            onDrop={(e) => {
              e.preventDefault();
              const src = draggingGenre || e.dataTransfer.getData("text/plain");
              if (src && !isBlocked) {
                void handleMove(src, node.name);
              }
            }}
            className={`group flex items-center gap-1.5 rounded-[5px] px-2 py-1.5 text-sm transition-colors ${
              isMovingThis
                ? "border border-accent bg-accent-soft text-accent-strong"
                : isDropOver
                  ? "border border-accent bg-accent-soft text-ink"
                  : isMoveTarget
                    ? "cursor-pointer border border-dashed border-accent-border/60 text-ink hover:bg-accent-soft"
                    : isBlocked && movingGenre
                      ? "cursor-not-allowed opacity-40"
                      : isActive
                        ? "bg-surface-active text-ink"
                        : "cursor-pointer text-ink hover:bg-surface-hover"
            }`}
            style={{ paddingLeft: `${8 + depth * 15}px` }}
            onClick={() => {
              if (movingGenre) {
                if (!isBlocked) void handleMove(movingGenre, node.name);
                return;
              }
              navigate({ name: "genre", genre: node.name });
            }}
          >
            {editMode && !movingGenre && (
              <GripVertical
                className="h-3.5 w-3.5 shrink-0 cursor-grab text-ink-subtle"
                aria-hidden="true"
              />
            )}
            {hasKids ? (
              <button
                type="button"
                aria-label={isExp ? `Recolher ${node.name}` : `Expandir ${node.name}`}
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

            {isActive && !editMode && (
              <span className="sarau-square-dot" aria-hidden="true" />
            )}

            <span className={`min-w-0 flex-1 truncate ${depth === 0 ? "font-semibold" : ""}`}>
              {node.name}
            </span>

            {isMoveTarget ? (
              <span className="rounded-[3px] bg-accent-soft px-1.5 py-0.5 text-[10px] font-semibold whitespace-nowrap text-accent-strong">
                Colocar aqui
              </span>
            ) : (
              <>
                <span className="text-[11px] tabular-nums text-ink-subtle">
                  {node.album_count}
                </span>
                <div
                  className={`items-center gap-0.5 ${
                    editMode ? "flex" : "hidden group-hover:flex"
                  }`}
                >
                  <button
                    type="button"
                    title={`Criar subgênero em ${node.name}`}
                    aria-label={`Criar subgênero em ${node.name}`}
                    onClick={(e) => {
                      e.stopPropagation();
                      setExpanded((prev) => ({ ...prev, [node.name.toLowerCase()]: true }));
                      setAddingUnder(node.name);
                      setAddInput("");
                      setRenamingGenre(null);
                      setDeletingGenre(null);
                    }}
                    className="btn-press rounded p-1 text-ink-subtle hover:bg-surface-elevated hover:text-accent-strong"
                  >
                    <Plus className="h-3.5 w-3.5" />
                  </button>
                  <button
                    type="button"
                    title={`Mover ${node.name} para outro pai`}
                    aria-label={`Mover ${node.name}`}
                    onClick={(e) => {
                      e.stopPropagation();
                      setEditMode(true);
                      setMovingGenre(node.name);
                      setAddingUnder(null);
                      setRenamingGenre(null);
                      setDeletingGenre(null);
                    }}
                    className="btn-press rounded p-1 text-ink-subtle hover:bg-surface-elevated hover:text-accent-strong"
                  >
                    <Move className="h-3 w-3" />
                  </button>
                  {editMode && depth > 0 && (
                    <button
                      type="button"
                      title={`Promover ${node.name} para raiz`}
                      aria-label={`Promover ${node.name} para raiz`}
                      onClick={(e) => {
                        e.stopPropagation();
                        void handleMove(node.name, null);
                      }}
                      className="btn-press rounded p-1 text-ink-subtle hover:bg-surface-elevated hover:text-ink"
                    >
                      <ArrowUpToLine className="h-3 w-3" />
                    </button>
                  )}
                  <button
                    type="button"
                    title={`Renomear ou mesclar ${node.name}`}
                    aria-label={`Renomear ${node.name}`}
                    onClick={(e) => {
                      e.stopPropagation();
                      setRenamingGenre(node.name);
                      setRenameInput(node.name);
                      setAddingUnder(null);
                      setDeletingGenre(null);
                    }}
                    className="btn-press rounded p-1 text-ink-subtle hover:bg-surface-elevated hover:text-ink"
                  >
                    <Pencil className="h-3 w-3" />
                  </button>
                  {editMode && (
                    <button
                      type="button"
                      title={`Remover ${node.name}`}
                      aria-label={`Remover ${node.name}`}
                      onClick={(e) => {
                        e.stopPropagation();
                        setDeletingGenre(isDeletingThis ? null : node.name);
                        setAddingUnder(null);
                        setRenamingGenre(null);
                      }}
                      className="btn-press rounded p-1 text-ink-subtle hover:bg-danger-soft hover:text-danger"
                    >
                      <Trash2 className="h-3 w-3" />
                    </button>
                  )}
                </div>
              </>
            )}
          </div>
        )}

        {/* Inline delete confirmation */}
        {isDeletingThis && (
          <div
            className="my-1 flex flex-col gap-2 rounded-[6px] border border-danger/40 bg-danger-soft p-2.5 text-xs"
            style={{ marginLeft: `${(depth + 1) * 14}px` }}
          >
            <div className="font-semibold text-ink">Remover "{node.name}"?</div>
            {tree?.tag_editing_enabled && (
              <label className="flex cursor-pointer items-center gap-1.5 text-[11px] text-ink-muted">
                <input
                  type="checkbox"
                  checked={removeFromFiles}
                  onChange={(e) => setRemoveFromFiles(e.target.checked)}
                />
                <span>Apagar também das tags nos arquivos</span>
              </label>
            )}
            <div className="flex items-center gap-1.5">
              <button
                type="button"
                disabled={busy}
                onClick={() => void handleRemove(node.name)}
                className="btn-press rounded-[4px] bg-danger px-2.5 py-1 text-[11px] font-semibold whitespace-nowrap text-ink"
              >
                Confirmar
              </button>
              <button
                type="button"
                onClick={() => setDeletingGenre(null)}
                className="btn-press rounded-[4px] bg-surface px-2.5 py-1 text-[11px] text-ink-muted hover:text-ink"
              >
                Cancelar
              </button>
            </div>
          </div>
        )}

        {/* Inline add subgenre input directly beneath branch */}
        {isAddingChild && (
          <div
            className="my-1 flex items-center gap-1.5 rounded-[6px] border border-accent-border bg-surface-elevated p-2"
            style={{ marginLeft: `${(depth + 1) * 14}px` }}
          >
            <input
              type="text"
              autoFocus
              value={addInput}
              onChange={(e) => setAddInput(e.target.value)}
              onKeyDown={(e) => {
                if (e.key === "Enter") void handleCreate(node.name);
                if (e.key === "Escape") setAddingUnder(null);
              }}
              placeholder={`Novo subgênero em ${node.name}…`}
              className="min-w-0 flex-1 rounded-[4px] border border-border bg-surface px-2 py-1 text-xs text-ink placeholder:text-ink-subtle"
            />
            <button
              type="button"
              disabled={busy || !addInput.trim()}
              onClick={() => void handleCreate(node.name)}
              className="btn-press rounded-[4px] bg-accent px-2.5 py-1 text-xs font-semibold whitespace-nowrap text-accent-ink disabled:opacity-40"
            >
              Criar
            </button>
            <button
              type="button"
              onClick={() => setAddingUnder(null)}
              aria-label="Cancelar criação"
              className="btn-press rounded p-1 text-ink-muted hover:text-ink"
            >
              <X className="h-3.5 w-3.5" />
            </button>
          </div>
        )}

        {hasKids && isExp && (
          <div className="border-l border-border-subtle/50" style={{ marginLeft: `${15 + depth * 15}px` }}>
            {node.children.map((kid) => renderBranch(kid, depth + 1))}
          </div>
        )}
      </div>
    );
  };

  return (
    <div className="flex flex-col gap-6 pb-10">
      <header className="flex flex-wrap items-end justify-between gap-4 border-b border-border pb-4">
        <div>
          <div className="flex items-center gap-2.5">
            <span className="sarau-square-dot" aria-hidden="true" />
            <h1 className="text-3xl font-bold tracking-tight text-ink">Gêneros</h1>
          </div>
          <p className="mt-1 text-sm tabular-nums text-ink-muted">
            {tree?.flat.length ?? 0} gêneros na árvore hierárquica
          </p>
        </div>
        <div className="flex flex-wrap items-center gap-2">
          <button
            type="button"
            onClick={() => {
              const next = !editMode;
              setEditMode(next);
              if (!next) {
                setMovingGenre(null);
                setAddingUnder(null);
                setRenamingGenre(null);
                setDeletingGenre(null);
              } else {
                setMode("tree");
              }
            }}
            className={`btn-press inline-flex items-center gap-2 rounded-[6px] border px-3.5 py-2 text-xs font-semibold whitespace-nowrap ${
              editMode
                ? "border-accent bg-accent text-accent-ink"
                : "border-border bg-surface text-ink hover:bg-surface-hover"
            }`}
          >
            <FolderTree className="h-3.5 w-3.5" />
            <span>{editMode ? "Concluir edição" : "Organizar árvore"}</span>
          </button>
          {editMode && tree?.tag_editing_enabled && (
            <button
              type="button"
              disabled={busy}
              onClick={() => void handleSync()}
              className="btn-press inline-flex items-center gap-1.5 rounded-[6px] border border-border bg-surface-elevated px-3 py-2 text-xs font-medium whitespace-nowrap text-ink hover:bg-surface-hover"
            >
              {busy ? (
                <Loader2 className="h-3.5 w-3.5 animate-spin text-accent" />
              ) : (
                <RefreshCw className="h-3.5 w-3.5 text-accent" />
              )}
              <span>Sincronizar tags</span>
            </button>
          )}
        </div>
      </header>

      {notice && (
        <button
          type="button"
          onClick={() => setNotice(null)}
          className="w-fit rounded-[6px] bg-ok-soft px-3.5 py-2 text-left text-xs font-medium text-ok"
        >
          {notice}
        </button>
      )}
      {error && (
        <button
          type="button"
          onClick={() => setError(null)}
          className="w-fit rounded-[6px] bg-danger-soft px-3.5 py-2 text-left text-xs font-medium text-danger"
        >
          {error}
        </button>
      )}

      <div className="grid gap-6 lg:grid-cols-[340px_minmax(0,1fr)]">
        {/* Interactive Tree / List Sidebar */}
        <aside className="flex max-h-[74vh] flex-col gap-3 rounded-[8px] border border-border-subtle bg-surface p-3.5">
          <div className="flex items-center gap-1 rounded-[6px] bg-surface-elevated p-1 text-xs font-medium">
            <button
              type="button"
              onClick={() => setMode("tree")}
              className={`flex flex-1 items-center justify-center gap-1.5 rounded-[4px] py-1.5 ${
                mode === "tree" ? "bg-surface-active text-ink" : "text-ink-muted hover:text-ink"
              }`}
            >
              <FolderTree className="h-3.5 w-3.5 text-accent" />
              <span>Árvore</span>
            </button>
            <button
              type="button"
              onClick={() => setMode("list")}
              className={`flex flex-1 items-center justify-center gap-1.5 rounded-[4px] py-1.5 ${
                mode === "list" ? "bg-surface-active text-ink" : "text-ink-muted hover:text-ink"
              }`}
            >
              <List className="h-3.5 w-3.5 text-accent" />
              <span>Lista</span>
            </button>
          </div>

          <div className="flex items-center gap-1.5">
            <div className="relative flex-1">
              <Search className="pointer-events-none absolute top-1/2 left-3 h-3.5 w-3.5 -translate-y-1/2 text-ink-subtle" />
              <input
                type="text"
                value={search}
                onChange={(e) => setSearch(e.target.value)}
                placeholder="Filtrar gêneros…"
                className="w-full rounded-[6px] border border-border-subtle bg-surface-elevated py-1.5 pr-3 pl-8 text-xs text-ink placeholder:text-ink-subtle"
              />
            </div>
            <button
              type="button"
              title="Novo gênero na raiz"
              onClick={() => {
                setMode("tree");
                setAddingUnder(addingUnder === "__ROOT__" ? null : "__ROOT__");
                setAddInput("");
              }}
              className="btn-press inline-flex items-center gap-1 rounded-[6px] border border-border bg-surface-elevated px-2.5 py-1.5 text-xs font-medium whitespace-nowrap text-ink hover:border-accent-border hover:text-accent-strong"
            >
              <Plus className="h-3.5 w-3.5 text-accent" />
              <span>Raiz</span>
            </button>
          </div>

          {/* Inline root genre creation */}
          {addingUnder === "__ROOT__" && (
            <div className="flex items-center gap-1.5 rounded-[6px] border border-accent-border bg-surface-elevated p-2">
              <input
                type="text"
                autoFocus
                value={addInput}
                onChange={(e) => setAddInput(e.target.value)}
                onKeyDown={(e) => {
                  if (e.key === "Enter") void handleCreate(null);
                  if (e.key === "Escape") setAddingUnder(null);
                }}
                placeholder="Novo gênero principal…"
                className="min-w-0 flex-1 rounded-[4px] border border-border bg-surface px-2 py-1 text-xs text-ink placeholder:text-ink-subtle"
              />
              <button
                type="button"
                disabled={busy || !addInput.trim()}
                onClick={() => void handleCreate(null)}
                className="btn-press rounded-[4px] bg-accent px-2.5 py-1 text-xs font-semibold whitespace-nowrap text-accent-ink disabled:opacity-40"
              >
                Criar
              </button>
              <button
                type="button"
                onClick={() => setAddingUnder(null)}
                aria-label="Cancelar"
                className="btn-press rounded p-1 text-ink-muted hover:text-ink"
              >
                <X className="h-3.5 w-3.5" />
              </button>
            </div>
          )}

          {/* Pinned Move Banner or Drag-to-Root dropzone */}
          {(movingGenre || draggingGenre) && (
            <div
              onDragOver={(e) => {
                if (!draggingGenre) return;
                e.preventDefault();
                setDragOverTarget("__ROOT__");
              }}
              onDragLeave={() => {
                if (dragOverTarget === "__ROOT__") setDragOverTarget(null);
              }}
              onDrop={(e) => {
                e.preventDefault();
                const src = draggingGenre || e.dataTransfer.getData("text/plain");
                if (src) void handleMove(src, null);
              }}
              className={`flex flex-col gap-2 rounded-[6px] border p-2.5 text-xs ${
                dragOverTarget === "__ROOT__"
                  ? "border-accent bg-accent-soft"
                  : "border-accent-border bg-surface-elevated"
              }`}
            >
              <div className="flex items-center justify-between gap-2">
                <span className="flex items-center gap-1.5 font-semibold text-accent-strong">
                  <span className="sarau-square-dot" aria-hidden="true" />
                  <span>
                    {movingGenre
                      ? `Movendo "${movingGenre}"`
                      : `Solte aqui para tornar "${draggingGenre}" raiz`}
                  </span>
                </span>
                {movingGenre && (
                  <button
                    type="button"
                    onClick={() => setMovingGenre(null)}
                    className="text-ink-muted hover:text-ink"
                  >
                    Cancelar
                  </button>
                )}
              </div>
              {movingGenre && (
                <>
                  <p className="text-[11px] text-ink-muted">
                    Toque no novo gênero pai na árvore abaixo ou promova para raiz.
                  </p>
                  <div className="flex flex-wrap items-center justify-between gap-2">
                    <button
                      type="button"
                      disabled={busy}
                      onClick={() => void handleMove(movingGenre, null)}
                      className="btn-press inline-flex items-center gap-1 rounded-[4px] bg-accent px-2.5 py-1 text-[11px] font-semibold whitespace-nowrap text-accent-ink"
                    >
                      <ArrowUpToLine className="h-3 w-3" />
                      <span>Tornar raiz</span>
                    </button>
                    {tree?.tag_editing_enabled && (
                      <label className="flex cursor-pointer items-center gap-1.5 text-[11px] text-ink-muted">
                        <input
                          type="checkbox"
                          checked={propagateMove}
                          onChange={(e) => setPropagateMove(e.target.checked)}
                        />
                        <span>Gravar nos arquivos</span>
                      </label>
                    )}
                  </div>
                </>
              )}
            </div>
          )}

          {editMode && !movingGenre && !draggingGenre && (
            <div className="flex items-center justify-between gap-2 rounded-[5px] bg-surface-elevated px-2.5 py-1.5 text-[11px] text-ink-muted">
              <span>Arraste um gênero sobre outro ou use os botões da linha.</span>
              {tree?.tag_editing_enabled && (
                <label className="flex shrink-0 cursor-pointer items-center gap-1 text-ink">
                  <input
                    type="checkbox"
                    checked={propagateMove}
                    onChange={(e) => setPropagateMove(e.target.checked)}
                  />
                  <span>Tags</span>
                </label>
              )}
            </div>
          )}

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
                      className={`flex w-full items-center justify-between gap-2 rounded-[5px] px-2.5 py-2 text-left text-sm ${
                        isActive ? "bg-surface-active text-ink" : "text-ink hover:bg-surface-hover"
                      }`}
                    >
                      <div className="min-w-0 flex-1">
                        <div className="flex items-center gap-2">
                          {isActive && <span className="sarau-square-dot" aria-hidden="true" />}
                          <span className="truncate font-medium">{g.name}</span>
                        </div>
                        {g.ancestors.length > 0 && (
                          <div className="truncate text-[11px] text-ink-subtle">
                            {g.ancestors.join(" › ")}
                          </div>
                        )}
                      </div>
                      <span className="text-[11px] tabular-nums text-ink-subtle">
                        {g.album_count}
                      </span>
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
                  role="button"
                  tabIndex={0}
                  onClick={() => navigate({ name: "genre", genre: root.name })}
                  onKeyDown={(e) => {
                    if (e.key === "Enter" || e.key === " ") {
                      e.preventDefault();
                      navigate({ name: "genre", genre: root.name });
                    }
                  }}
                  className="flex cursor-pointer flex-col gap-2.5 rounded-[8px] border border-border-subtle bg-surface p-4 hover:border-accent-border hover:bg-surface-hover"
                >
                  <div className="flex items-center justify-between gap-2">
                    <span className="truncate text-base font-bold text-ink">{root.name}</span>
                    {root.children.length > 0 && (
                      <span className="rounded-[3px] border border-accent-border bg-accent-soft px-1.5 py-0.5 text-[10px] font-semibold tabular-nums text-accent-strong">
                        {root.children.length} sub
                      </span>
                    )}
                  </div>
                  <div className="flex items-center gap-2 text-xs tabular-nums text-ink-muted">
                    <span>{root.album_count} álbuns</span>
                    <span className="sarau-datum-sep" aria-hidden="true" />
                    <span>{root.song_count} faixas</span>
                  </div>
                  {root.children.length > 0 && (
                    <div className="mt-1 flex flex-wrap gap-1.5">
                      {root.children.slice(0, 4).map((kid) => (
                        <button
                          key={kid.name}
                          type="button"
                          onClick={(e) => {
                            e.stopPropagation();
                            navigate({ name: "genre", genre: kid.name });
                          }}
                          className="rounded-[4px] border border-border-subtle bg-surface-elevated px-2 py-0.5 text-[11px] text-ink-muted hover:text-ink"
                        >
                          {kid.name}
                        </button>
                      ))}
                    </div>
                  )}
                </div>
              ))}
            </div>
          ) : (
            <>
              <div className="flex flex-col gap-3 rounded-[8px] border border-border-subtle bg-surface p-5">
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
                    <h2 className="text-2xl font-bold tracking-tight text-ink">{selectedGenre}</h2>
                    <p className="text-sm tabular-nums text-ink-muted">
                      {albums.length} álbuns (incluindo subgêneros)
                    </p>
                  </div>
                  <div className="flex flex-wrap items-center gap-2">
                    <button
                      type="button"
                      disabled={Boolean(mixing)}
                      onClick={() => playGenreMix(selectedGenre, "albums")}
                      className="btn-press inline-flex items-center gap-2 rounded-[6px] bg-accent px-4 py-2 text-xs font-semibold whitespace-nowrap text-accent-ink hover:bg-accent-strong"
                    >
                      <Shuffle className="h-3.5 w-3.5" />
                      <span>Mix por álbuns</span>
                    </button>
                    {(() => {
                      const inIpod = ipodGenres.some(
                        (g) => g.trim().toLowerCase() === selectedGenre.trim().toLowerCase(),
                      );
                      return (
                        <button
                          type="button"
                          onClick={() => void toggleIpodGenre(selectedGenre)}
                          title="Inclui este gênero e todos os seus subgêneros"
                          className={`btn-press inline-flex items-center gap-1.5 rounded-[6px] border px-3 py-2 text-xs font-semibold whitespace-nowrap ${
                            inIpod
                              ? "border-accent-border bg-accent-soft text-accent-strong"
                              : "border-border bg-surface text-ink-muted hover:bg-surface-hover hover:text-ink"
                          }`}
                        >
                          <HardDrive className="h-3.5 w-3.5" />
                          <span>{inIpod ? "No iPod" : "iPod"}</span>
                        </button>
                      );
                    })()}
                    <button
                      type="button"
                      disabled={Boolean(mixing)}
                      onClick={() => playGenreMix(selectedGenre, "tracks")}
                      className="btn-press inline-flex items-center gap-2 rounded-[6px] border border-border bg-surface-elevated px-4 py-2 text-xs font-semibold whitespace-nowrap text-ink hover:bg-surface-hover"
                    >
                      <Shuffle className="h-3.5 w-3.5 text-accent" />
                      <span>Mix por faixas</span>
                    </button>
                    <button
                      type="button"
                      onClick={() => {
                        setEditMode(true);
                        setMode("tree");
                        setMovingGenre(selectedGenre);
                      }}
                      className="btn-press inline-flex items-center gap-1.5 rounded-[6px] border border-border bg-surface-elevated px-3.5 py-2 text-xs font-medium whitespace-nowrap text-ink-muted hover:text-ink"
                    >
                      <Move className="h-3.5 w-3.5 text-accent" />
                      <span>Mover na árvore</span>
                    </button>
                  </div>
                </div>
                {selectedNode && selectedNode.children.length > 0 && (
                  <div className="flex flex-wrap gap-1.5 pt-1">
                    {selectedNode.children.map((kid) => (
                      <button
                        key={kid.name}
                        type="button"
                        onClick={() => navigate({ name: "genre", genre: kid.name })}
                        className="inline-flex items-center gap-1.5 rounded-[4px] border border-border-subtle bg-surface-elevated px-2.5 py-1 text-xs text-ink hover:border-accent-border hover:text-accent-strong"
                      >
                        <span>{kid.name}</span>
                        <span className="tabular-nums text-ink-subtle">{kid.album_count}</span>
                      </button>
                    ))}
                  </div>
                )}
              </div>

              {albumsLoading ? (
                <StateNotice kind="loading" message="Carregando álbuns…" />
              ) : albums.length === 0 ? (
                <StateNotice kind="empty" message="Nenhum álbum neste gênero ainda." />
              ) : (
                <div className="album-grid">
                  {albums.map((alb) => (
                    <AlbumCard key={alb.id} album={alb} />
                  ))}
                </div>
              )}
            </>
          )}
        </section>
      </div>
    </div>
  );
}
