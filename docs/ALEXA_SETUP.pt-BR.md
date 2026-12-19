# Configurando a Alexa Direta com o Sarau (sem Home Assistant)

> [English](./ALEXA_SETUP.md) · **Português (BR)** · [Español](./ALEXA_SETUP.es.md)

O **Sarau Hub** inclui um **Alexa Device Adapter** nativo e um **proxy de login Amazon PKCE embutido**:

- **Webhook da Skill:** `POST /api/alexa/skill`
- **Fluxo contínuo MP3 (`ffmpeg`):** `GET /api/alexa/live/{gen}.mp3?exp=...&sig=...`
- **Proxy de áudio por faixa (HMAC-SHA256):** `GET /api/alexa/stream/{track_id}?exp=...&sig=...`
- **Proxy de capa assinado:** `GET /api/alexa/cover/{cover_id}?exp=...&sig=...`
- **Health check:** `GET /api/alexa/health`

![Fluxo da Alexa Direta com o Sarau](./assets/alexa-flow.png)

## Por que este fluxo é seguro e fluido?

- **Privacidade:** todas as URLs de áudio/capa usam assinatura **HMAC-SHA256 com expiração (6 h)**. Seu Navidrome **nunca** fica exposto à internet.
- **Sem Home Assistant:** o login Amazon acontece direto dentro do `sarau-hub` (sem portas extras e sem DevTools).
- **Sem `HTTP 429` nos controles:** após um único *wake* inicial (`abrir sarau`), o Echo se conecta a um stream contínuo gerado pelo `ffmpeg` dentro do Hub. A partir daí, **Play, Pause (silêncio digital), Próxima, Anterior e Seek** acontecem **100% localmente** — sem disparar chamadas à nuvem da Amazon a cada clique.

---

## Passo 1 — Expor somente `/api/alexa` via HTTPS

A Amazon exige um endpoint **HTTPS válido** (com certificado reconhecido). Exponha **apenas** o caminho `/api/alexa`, nunca a raiz inteira do Hub ou o Navidrome.

### Opção A — Tailscale Funnel (mais simples, sem abrir portas no roteador)

No servidor onde roda o `sarau-hub`:

```bash
tailscale funnel --bg --set-path=/sarau-alexa http://127.0.0.1:4545/api/alexa
```

Verifique:

```bash
curl -sSf https://seu-host.ts.net/sarau-alexa/health
```

### Opção B — Caddy (com domínio próprio)

```caddyfile
sarau.exemplo.com {
    handle_path /sarau-alexa/* {
        reverse_proxy 127.0.0.1:4545 {
            rewrite * /api/alexa{uri}
        }
    }
}
```

### Opção C — Nginx (com domínio próprio + Certbot)

```nginx
location /sarau-alexa/ {
    proxy_pass http://127.0.0.1:4545/api/alexa/;
    proxy_http_version 1.1;
    proxy_set_header Host $host;
    proxy_set_header X-Forwarded-Proto $scheme;
    proxy_buffering off;
}
```

> [!IMPORTANT]
> Em qualquer proxy reverso, desative o buffering (`proxy_buffering off` no Nginx) para que o stream contínuo MP3 flua sem atraso.

---

## Passo 2 — Ativar a Alexa no `.env` do Hub

Gere um segredo forte:

```bash
openssl rand -hex 32
```

Adicione (ou atualize) estas linhas no `.env` do servidor:

```dotenv
SARAU_ALEXA_ENABLED=true
SARAU_ALEXA_DEVICE_NAME=Alexa
SARAU_ALEXA_PUBLIC_URL=https://seu-host.ts.net/sarau-alexa
SARAU_ALEXA_SECRET=cole_aqui_o_segredo_gerado
SARAU_ALEXA_DOMAIN=amazon.com.br
SARAU_ALEXA_LOCALE=pt-BR
SARAU_ALEXA_INVOCATION=sarau
```

| País / Região | `SARAU_ALEXA_DOMAIN` | `SARAU_ALEXA_LOCALE` |
| :--- | :--- | :--- |
| Brasil | `amazon.com.br` | `pt-BR` |
| Estados Unidos | `amazon.com` | `en-US` |
| Reino Unido | `amazon.co.uk` | `en-GB` |
| Alemanha | `amazon.de` | `de-DE` |
| Espanha | `amazon.es` | `es-ES` |
| França | `amazon.fr` | `fr-FR` |
| Itália | `amazon.it` | `it-IT` |

Reinicie o container para aplicar:

```bash
docker compose up -d --build
```

---

## Passo 3 — Criar a Custom Skill gratuita na Amazon

1. Acesse [developer.amazon.com/alexa/console/ask](https://developer.amazon.com/alexa/console/ask) com a **mesma conta Amazon** vinculada ao seu Echo.
2. Clique em **Create Skill**:
   - **Name:** `Sarau`
   - **Primary locale:** `Portuguese (BR)` (ou o idioma do seu Echo)
   - **Type:** `Other` → **Custom**
   - **Hosting:** `Provision your own`
3. No menu lateral, abra **Interfaces**, ative **Audio Player** e clique em **Save Interfaces**.
4. Abra **Interaction Model → JSON Editor**:
   - Cole todo o conteúdo de [`infra/alexa/interaction-model-pt-BR.json`](../infra/alexa/interaction-model-pt-BR.json).
   - Clique em **Save Model** e depois em **Build Model**.
5. Abra **Endpoint**:
   - Selecione **HTTPS**.
   - **Default Region:** `https://seu-host.ts.net/sarau-alexa/skill` (troque pelo seu domínio do Passo 1).
   - **SSL certificate type:** `My development endpoint is a sub-domain of a domain that has a wildcard certificate from a certificate authority`.
   - Clique em **Save Endpoints**.
6. Abra a aba **Test** e mude o seletor de `Off` para **Development**.

> [!NOTE]
> No modo **Development**, a skill já funciona nos Echos reais da sua conta imediatamente — não é necessário publicar na loja da Amazon.

---

## Passo 4 — Conectar sua conta Amazon em 1 clique (Plug & Play)

Para que seus Echos apareçam automaticamente no seletor de dispositivos e comecem a tocar ao clicar neles:

1. No **Sarau** (Desktop, Web ou Android), abra **Configurações → Alexa Direta**.
2. Clique em **Entrar com Amazon**.
3. Uma página de login é aberta através do **proxy PKCE embutido no próprio `sarau-hub`** — faça login normalmente (incluindo 2FA se ativado).
4. Ao concluir, o Hub salva o `refresh_token` localmente no SQLite, renova cookies automaticamente quando necessário e descobre todos os seus alto-falantes Echo online.

<details>
<summary>Fallback avançado: colar cookie de sessão manualmente</summary>

Se o login embutido encontrar algum desafio extra da Amazon (ex.: verificação anti-bot temporária), abra o painel avançado **Usar cookie manualmente** em **Configurações → Alexa Direta**:

1. Acesse o portal Alexa do seu país logado na conta Amazon.
2. Abra o DevTools (**F12** → aba **Network / Rede**), selecione uma requisição autenticada e copie o valor completo do cabeçalho **Cookie**.
3. Cole no campo **Cookie da sessão Amazon** e clique em **Conectar e descobrir Echos**.

</details>

---

## Passo 5 — Usando no dia a dia

- **Pelo app (recomendado):** dê play em qualquer música ou álbum, abra o **Seletor de Dispositivos** e clique no seu Echo (ex.: `Echo da Sala`). O Hub envia o wake inicial (`abrir sarau`) e o áudio passa a fluir pelo stream contínuo.
- **Por voz:** você também pode falar direto para o Echo:
  - *"Alexa, abrir Sarau"*
  - *"Alexa, próxima"* / *"Alexa, anterior"*
  - *"Alexa, pausar"* / *"Alexa, continuar"*

Enquanto o Echo estiver ativo, todos os controles (PC, celular, Fire TV) refletem o estado real da sessão em tempo real.

---

## Passo 6 — Solução de Problemas

| Problema | Como resolver |
| :--- | :--- |
| Health check `/sarau-alexa/health` não responde `200` | Confira se o Funnel/proxy está apontando para `http://127.0.0.1:4545/api/alexa` e se `SARAU_ALEXA_ENABLED=true` está ativo no container. |
| Skill diz que não conseguiu se conectar ao endpoint | Verifique se o certificado HTTPS é válido, se a URL termina com `/skill` e se você selecionou a opção *sub-domain wildcard certificate* no Endpoint da Amazon. |
| "Não encontrei a skill Sarau" no Echo | Confirme que a aba **Test** está em **Development**, que o **Primary locale** bate com o idioma do Echo e que você está na mesma conta Amazon. |
| Nenhum Echo aparece após login | Clique em **Sincronizar Echos** nas configurações; apenas dispositivos da família Echo online com suporte a áudio são listados. |
| Primeiro wake demora ou falha com `429` | O Hub já faz retries automáticos. Aguarde alguns segundos antes de alternar de dispositivo repetidamente; depois de conectado, Play/Pause/Next/Seek não chamam mais a API da Amazon. |
| Erro de `ffmpeg` ou stream silencioso | Confirme que a imagem Docker está atualizada (`docker compose up -d --build`) e rode `docker exec sarau-hub ffmpeg -version`. |
| Quero inspecionar logs do adaptador | Execute `docker logs --tail 100 -f sarau-hub` (nenhum cookie ou senha é impresso nos logs). |
