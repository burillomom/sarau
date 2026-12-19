import { useEffect, useState } from "react";
import type { HomeShelf } from "../types/protocol";
import { getHome } from "../lib/api";
import { useStrings } from "../lib/i18n";
import { useSarauStore } from "../store/useSarauStore";
import { AlbumCard } from "../components/AlbumCard";
import { StateNotice } from "../components/StateNotice";

function Shelf({
  title,
  albums,
}: {
  title: string;
  albums: HomeShelf["recent"];
}) {
  if (albums.length === 0) return null;
  return (
    <section className="flex flex-col gap-4">
      <h2 className="text-lg font-semibold tracking-tight text-ink">{title}</h2>
      <div className="album-grid">
        {albums.slice(0, 12).map((album) => (
          <AlbumCard key={album.id} album={album} />
        ))}
      </div>
    </section>
  );
}

export function HomeView() {
  const t = useStrings();
  const config = useSarauStore((s) => s.config);
  const [shelf, setShelf] = useState<HomeShelf | null>(null);
  const [error, setError] = useState<string | null>(null);
  const [loading, setLoading] = useState(true);

  useEffect(() => {
    let cancelled = false;
    setLoading(true);
    setError(null);
    getHome(config)
      .then((data) => {
        if (!cancelled) {
          setShelf(data);
          setLoading(false);
        }
      })
      .catch((err) => {
        if (!cancelled) {
          setError(err instanceof Error ? err.message : "Erro ao carregar sua biblioteca.");
          setLoading(false);
        }
      });
    return () => {
      cancelled = true;
    };
  }, [config]);

  if (loading) {
    return <StateNotice kind="loading" message="Carregando biblioteca..." />;
  }

  if (error || !shelf) {
    return (
      <div className="py-12">
        <StateNotice
          kind="error"
          title="Não foi possível conectar ao Hub"
          message={error ?? "Verifique se o Sarau Hub e o Navidrome estão em execução."}
          showConfigure
        />
      </div>
    );
  }

  const isEmpty =
    shelf.recent.length === 0 &&
    shelf.newest.length === 0 &&
    shelf.frequent.length === 0 &&
    shelf.random.length === 0;

  if (isEmpty) {
    return (
      <div className="py-12">
        <StateNotice
          kind="empty"
          title="Biblioteca vazia"
          message="Adicione músicas ao seu servidor Navidrome para começar a ouvir no Sarau."
        />
      </div>
    );
  }

  return (
    <div className="flex flex-col gap-10">
      <header>
        <h1 className="text-3xl font-semibold tracking-tight text-ink">{t.navHome}</h1>
      </header>

      <Shelf title={t.recentlyPlayed} albums={shelf.recent} />
      <Shelf title={t.recentlyAdded} albums={shelf.newest} />
      <Shelf title={t.albums} albums={shelf.frequent} />
      <Shelf title={t.shuffle} albums={shelf.random} />
    </div>
  );
}
