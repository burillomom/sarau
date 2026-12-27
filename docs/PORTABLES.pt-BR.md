# Players Portáteis, Sync Multi-Perfil e Temas Personalizados

> [English](./PORTABLES.md) · **Português (BR)**

O **Sarau Desktop** tem a aba **Portáteis** para sincronizar músicas com players USB (DAPs) usando regras próprias para cada aparelho, instalar temas prontos para **Rockbox** e **EchoPod**, mostrar selos de presença do álbum no PC e no Android, e importar histórico offline de volta para o **Wrapped**.

![Vitrine Sarau Portáteis](./assets/portables-showcase.png)

## Sumário

1. [Segurança e Arquitetura](#1-segurança-e-arquitetura)
2. [Perfis Prontos e Personalizados](#2-perfis-prontos-e-personalizados)
3. [O que cada regra do perfil faz](#3-o-que-cada-regra-do-perfil-faz)
4. [Selos de Presença no PC e no Android](#4-selos-de-presença-no-pc-e-no-android)
5. [Temas Rockbox para iPod 5.5G / Classic](#5-temas-rockbox-para-ipod-55g--classic)
6. [FiiO Snowsky Echo Mini e Temas EchoPod](#6-fiio-snowsky-echo-mini-e-temas-echopod)
7. [Scrobbles Offline (`.scrobbler.log` → Wrapped)](#7-scrobbles-offline-scrobblerlog--wrapped)
8. [Higiene de Espaço e Capas](#8-higiene-de-espaço-e-capas)
9. [Solução de Problemas](#9-solução-de-problemas)

---

## 1. Segurança e Arquitetura

![Fluxo Sarau Portáteis em 4 etapas](./assets/portable-sync-flow.png)

Toda sincronização foi pensada para nunca colocar sua biblioteca em risco:

- **Sempre copy-only:** o Sarau nunca renomeia, reescreve tags, transcodifica nem apaga arquivos do seu servidor/Navidrome. Conversões de áudio, redimensionamento de capa e limpeza de tags acontecem **somente na cópia** gravada no aparelho portátil.
- **Prévia (`dry-run`) antes de copiar:** você enxerga antes o que vai entrar na fila, o espaço estimado e quais arquivos já estão lá.
- **Flush seguro no disco:** ao final da transferência, o app executa `sync` para descarregar caches no FAT32/exFAT. Mesmo assim, sempre ejete o aparelho pelo sistema antes de puxar o cabo.
- **Sem poluição de `.lrc`:** por padrão, arquivos de letra ficam de fora para poupar espaço e acelerar o scan no player.

---

## 2. Perfis Prontos e Personalizados

Abra **Portáteis** na barra lateral do Sarau Desktop. Três perfis já vêm prontos e você pode editá-los ou criar novos perfis para qualquer player USB:

| ID do perfil | Aparelho alvo | Áudio padrão | Capa padrão | Tags | Pasta |
| :--- | :--- | :--- | :--- | :--- | :--- |
| `ipod-rockbox` | iPod Video 5.5G / Classic com Rockbox | `FLAC 16/44` | `cover.jpg` (300 px) | Mantém tags limpas | `/Music` |
| `echo-mini` | FiiO Snowsky Echo Mini (original ou EchoPod) | `MP3 320 CBR` | JPEG baseline embutido (500 px) | **ID3v2.3** + **gênero único** | `/SD/Music` |
| `sony-walkman` | Sony Walkman / MP3 estilo pendrive | `MP3 320 CBR` | JPEG baseline embutido (300 px) | **ID3v2.3** + **gênero único** | `/MUSIC` |

Os perfis ficam salvos no **Sarau Hub**, então suas filas e registros de álbuns sincronizados continuam lá entre reinicializações e aparecem em outros dispositivos.

---

## 3. O que cada regra do perfil faz

| Opção | Valores | Por que importa |
| :--- | :--- | :--- |
| **Formato de áudio** | `FLAC 16/44`, `MP3 320 CBR`, `MP3 192 CBR` | Equilibra qualidade e espaço. A conversão acontece sob demanda pelo proxy do Hub. |
| **Modo da capa** | `Pasta (cover.jpg)`, `Embutida (ID3)`, `Ambos`, `Nenhuma` | O Rockbox lê `cover.jpg` rápido na pasta; Walkman e Echo Mini costumam exigir capa embutida em cada faixa. |
| **Tamanho máximo da capa** | ex.: `300 px`, `500 px`, `600 px` | JPEGs progressivos muito grandes travam ou deixam players antigos lentos. O Sarau grava **JPEG baseline** já redimensionado. |
| **Compatibilidade ID3v2.3** | Ligado / Desligado | Vários players antigos não leem ID3v2.4 UTF-8 direito. Ativar grava ID3v2.3 apenas na cópia. |
| **Colapsar para gênero único** | Ligado / Desligado | Evita que firmwares quebrem múltiplos gêneros em entradas bagunçadas no menu. Mantém só o gênero principal na cópia. |
| **Pasta de música** | ex.: `/Music`, `/SD/Music`, `/MUSIC` | Aponta exatamente para onde o firmware lê (memória interna ou cartão microSD). |
| **Excluir letras** | Ligado / Desligado | Ignora arquivos `.lrc` na cópia para economizar espaço e tempo de leitura. |

---

## 4. Selos de Presença no PC e no Android

Quando uma sincronização termina (ou ao escanear um player conectado), o Sarau Desktop envia ao **Sarau Hub** a lista de álbuns presentes naquele perfil:

- `PUT /api/portable/profiles/{id}/synced` — atualiza no Hub os álbuns presentes naquele aparelho.
- `GET /api/portable/album-devices` — devolve o mapa de selos por álbum (`No iPod`, `No Echo Mini`, `Na fila`, etc.).

Tanto o **Desktop** quanto o **Android (Celular e Tablet)** mostram esses selos direto nos cards e na página do álbum, facilitando saber o que já está no bolso antes de montar a fila.

---

## 5. Temas Rockbox para iPod 5.5G / Classic

O Sarau traz dois temas originais em **320×240** para iPod Video 5.5G / Classic, cada um em **5 cores de destaque** (`brass`, `mint`, `coral`, `indigo` e `berry`):

1. **`Sarau Gabinete`** — Visual escuro inspirado no app desktop, fontes Satoshi bitmap (`.fnt`) e tela própria de **USB Conectado**.
2. **`Sarau VFD Deck`** — Visual deck fósforo Y2K com barra de progresso segmentada, **barra dinâmica de volume** (substitui o `kbps` enquanto você altera o volume), trilho LED (`SHF` / `RPT` / `HOLD`) e tela USB no mesmo estilo.

### 5.1 Instalar em 1 clique pelo Desktop

1. Conecte o iPod com Rockbox via USB (precisa ter a pasta `.rockbox/` na raiz).
2. Abra **Portáteis** no Sarau Desktop e escolha o perfil `ipod-rockbox`.
3. Selecione a família (`Gabinete` ou `VFD Deck`) e a cor desejada.
4. Clique em **Instalar Tema**.
5. Ejete com segurança. No iPod: **Settings → Theme Settings → Browse Theme Files** e escolha `sarau-vfd-brass` (ou outro tom).

### 5.2 Recompilar ou personalizar

O gerador fica em [`tools/rockbox-theme/build_theme.py`](../tools/rockbox-theme/build_theme.py) e os arquivos compilados ficam em `apps/desktop/src-tauri/rockbox-theme/`.

Requisitos: Python 3 e Pillow (`pip install pillow`):

```bash
# Gera novamente os 10 temas (5 Gabinete + 5 VFD Deck) e fontes .fnt
python3 tools/rockbox-theme/build_theme.py

# Também gera prévias PNG 2x usando qualquer capa de teste
python3 tools/rockbox-theme/build_theme.py \
  --preview-dir ./previews \
  --cover /caminho/para/uma-capa.jpg
```

Você também pode definir `SARAU_PREVIEW_COVER=/caminho/para/capa.jpg` em vez de `--cover`. Sem imagem informada, o script desenha um disco procedural limpo.

---

## 6. FiiO Snowsky Echo Mini e Temas EchoPod

O **FiiO Snowsky Echo Mini** (`320×170` IPS) roda tanto o firmware original quanto o [**EchoPod**](https://github.com/justinmunger/echopod) (firmware open-source alternativo com Cover Flow e suporte a temas `.echotheme`).

> [!WARNING]
> **Trocar o firmware de um player envolve risco.** Confirme sempre a revisão exata do hardware e capacidade (ex.: 8 GB), faça backup do microSD antes, confira o checksum `sha256sum` da imagem e guarde o firmware oficial da FiiO caso queira reverter. O Sarau **nunca** faz flash automático de firmware — o botão de instalação copia apenas arquivos de tema.

### 6.1 Estrutura de pastas no EchoPod

O EchoPod procura os temas em `.echo/Themes/` na raiz do aparelho ou do microSD:

```text
<RAIZ_DO_ECHO>/
├── .echo/
│   └── Themes/
│       ├── sarau-k7.echotheme
│       └── sarau-k7-vfd.echotheme
└── SD/
    └── Music/
```

### 6.2 Temas Sarau inclusos para EchoPod

Dois temas feitos sob medida para EchoPod (`v0.16+`):

- **`Sarau K7`** — Fita K7 anos 80 em tela cheia com a capa do álbum de ponta a ponta, rolos de motor girando sobrepostos, fonte Satoshi e Cover Flow com destaque âmbar.
- **`Sarau K7 VFD`** — Deck fósforo com dígitos 7 segmentos retos inspirado em aparelhos Hi-Fi clássicos.

### 6.3 Instalar em 1 clique pelo Desktop

1. Conecte o Echo Mini (ou o cartão microSD) via USB com a pasta `.echo/Themes/` visível.
2. Abra **Portáteis** no Sarau Desktop e selecione o perfil `echo-mini`.
3. Clique em **Instalar Temas EchoPod**.
4. Ejete com segurança e ative **`Sarau K7`** ou **`Sarau K7 VFD`** no menu de temas do EchoPod.

### 6.4 Editar e empacotar `.echotheme`

Os arquivos-fonte editáveis e as fontes Satoshi estáticas ficam em [`extras/echopod-themes/`](../extras/echopod-themes/):

- `sarau-k7.toml`, `sarau-k7-home.scene`, `sarau-k7-np.scene`
- `sarau-k7-vfd.toml`, `sarau-k7-vfd-home.scene`, `sarau-k7-vfd-np.scene`
- `satoshi_bold.ttf`, `satoshi_medium.ttf`, `satoshi_regular.ttf`

Depois de editar algum `.toml` ou `.scene`, reempacote com o script oficial `tools/theme_pack.py` do EchoPod e valide no previewer `echo_preview.wasm` antes de copiar para `.echo/Themes/`.

---

## 7. Scrobbles Offline (`.scrobbler.log` → Wrapped)

Ouvir fora de casa sem Wi-Fi não precisa deixar buracos no seu histórico:

1. No Rockbox, ative **Settings → Playback Settings → Last.fm Log** (`Yes`). O player passa a gravar `.scrobbler.log` na raiz do disco.
2. Conecte o iPod no PC e abra **Portáteis** no Sarau Desktop.
3. Clique em **Importar `.scrobbler.log`**.
4. O Sarau lê cada faixa concluída, **evita duplicatas** em reimportações, cruza com o catálogo do Hub e soma tudo em **Estatísticas / Wrapped mensal**.

> [!TIP]
> Se você também configurar o **ListenBrainz** nas Configurações (veja [`SETUP.pt-BR.md`](./SETUP.pt-BR.md#8-listenbrainz-scrobbling-e-wrapped-mensal)), os plays ao vivo nos clientes Sarau são enviados automaticamente.

---

## 8. Higiene de Espaço e Capas

Na aba **Portáteis**, você também pode auditar o player conectado antes de copiar mais discos:

- **Detecção de álbuns duplicados:** aponta pastas repetidas (por exemplo, um álbum antigo em MP3 convivendo com o FLAC novo) para liberar espaço com segurança.
- **Varredura de capas pesadas:** lista faixas com imagens embutidas grandes demais que deixam o player lento.
- **Resumo de disco:** exibe espaço livre vs. usado e o tamanho estimado da fila antes do sync.

---

## 9. Solução de Problemas

| Sintoma | Causa provável | Como resolver |
| :--- | :--- | :--- |
| Aparelho não aparece no Linux | Ponto de montagem diferente ou volume ainda não montado. | O Sarau varre `/run/media/$USER`, `/media/$USER` e `/mnt`. Monte o player no gerenciador de arquivos e clique em **Atualizar**. |
| `.echo/Themes` não encontrada | EchoPod ainda não iniciou com o microSD ou partição errada. | Ligue o EchoPod uma vez com o microSD inserido ou monte a raiz do cartão e confirme a pasta `.echo/Themes/`. |
| Gêneros quebrando no Echo Mini / Walkman | Tags com vários gêneros separados (`Rock / Indie / Alt`). | Ative **Colapsar para gênero único** + **ID3v2.3** no perfil e resincronize o álbum. |
| Capa não aparece no Echo Mini / Walkman | Capa apenas em `cover.jpg` ou JPEG progressivo. | Defina o modo de capa como `Embutida (ID3)` ou `Ambos` com `300–500 px` (o Sarau converte para JPEG baseline). |
| Selos de dispositivo não aparecem no Android | Desktop ainda não enviou o scan ou app não atualizou. | Conclua um sync/scan no Desktop e puxe para atualizar no app Android. |
| Tema Rockbox fora de escala ou com fonte padrão | Modelo diferente de `320×240` ou tema não selecionado. | Os temas inclusos são feitos para `320×240` (iPod Video 5.5G / Classic). Confira em **Settings → Theme Settings**. |
