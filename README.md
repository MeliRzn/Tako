# Tako · API de comunidades e chat em Go
> [App Android e backend legado](ANDROID.md): o serviço em `backend/` usa `compose.legacy.yaml`. O Compose padrão usa a API Go da raiz. Não execute ambos na mesma porta.

Este é o manual do servidor e do aplicativo. A referência completa está no fim desta página, com método, caminho, autorização, corpo e resposta de cada operação. O servidor também publica um catálogo em `/docs/` e o [OpenAPI 3.0.3](docs/openapi.json) para importar no Postman ou Insomnia. Configure a origem após importar; o contrato usa `/` e os caminhos já incluem `/v1`.

[Instalação](#instalacao) · [Autenticação](#conta) · [Social](#social) · [Mensagens](#mensagens) · [WebSocket](#realtime) · [Integrações](#servicos) · [Operação](#operacao) · [Todas as rotas](#rotas)

<a id="instalacao"></a>
## Instalação e configuração

**Local, sem serviços externos:** instale Go 1.24 ou superior e execute `go run .` a partir da raiz. A API grava `tako.json` e `uploads/` no diretório de execução. O servidor local escuta em `:8080`; use uma rede de desenvolvimento isolada.

**Docker Compose:** defina `POSTGRES_PASSWORD` com valor alfanumérico aleatório em `.env`, na raiz. Não envie o arquivo ao repositório. Execute `docker compose up -d --build` para iniciar PostgreSQL, Redis e API em `http://localhost:8080`. Use `docker compose logs -f api` para ver a inicialização. A porta publicada fica vinculada ao loopback do host. Os dados locais em JSON não são importados automaticamente para o PostgreSQL.

**Variáveis:** o Compose lê `.env`; `go run .` usa variáveis exportadas no ambiente, não carrega esse arquivo sozinho. Opcionais não configuradas deixam recursos específicos indisponíveis sem impedir o chat local.

| Variável | Uso |
|---|---|
| `DATABASE_URL` | URL PostgreSQL para execução direta. Compose monta a URL interna usando `POSTGRES_PASSWORD`. |
| `REDIS_ADDR` | `host:porta` para o limite compartilhado de requisições, definido como `redis:6379` no Compose. |
| `PUBLIC_URL` | Origem HTTPS pública, sem caminho, como `https://tako.lagoshost.com.br`. Habilita os botões nos e-mails. |
| `TRUSTED_PROXY_IP` | IP exato do proxy visto pela API. Apenas esse IP pode informar `X-Real-IP`; deixe vazio sem proxy. |
| `SMTP_ADDR`, `SMTP_FROM`, `SMTP_USER`, `SMTP_PASSWORD` | `host:587`, remetente, usuário e senha. Envio assíncrono com STARTTLS na porta 587 ou TLS implícito na 465, exigindo certificado válido. Sem endereço ou remetente válidos, envio retorna 503. |
| `TAKO_FOUNDERS` | IDs permanentes dos fundadores separados por vírgula, sem privilégios de administração. |
| `TAKO_DATA_KEY` | Chave AES-256 em hexadecimal (64 dígitos), guardada fora do Git e do app. Veja a migração abaixo. |
| `TAKO_ADMINS` | IDs de contas administradoras, separados por vírgulas. Não use nomes ou e-mails. |
| `LIVEKIT_URL`, `LIVEKIT_KEY`, `LIVEKIT_SECRET` | URL pública WSS, chave de API e segredo de pelo menos 32 bytes do projeto LiveKit. |
| `S3_ENDPOINT`, `S3_REGION`, `S3_BUCKET`, `S3_ACCESS_KEY`, `S3_SECRET_KEY` | Endpoint sem bucket ou parâmetros, região (padrão `us-east-1`), bucket privado existente e par de acesso. |
| `FCM_CREDENTIALS` | Caminho do arquivo JSON de conta de serviço do Firebase no ambiente da API. |
| `BOT_URL`, `BOT_SECRET`, `BOT_CHANNEL` | Webhook HTTPS, segredo de assinatura e ID de um canal público explicitamente autorizado. |
| `METRICS_ADDR`, `GRAFANA_PASSWORD` | Listener privado de métricas (`:9091` no Compose) e senha inicial do Grafana. |

### Pterodactyl

Use um egg Go com Go 1.24+ e acesso aos módulos, ou um egg Linux que execute binários. Não é preciso Docker Compose dentro do painel.

1. Envie o projeto para `/home/container` (inclua `docs/`, `client.mjs` e `call.html` para compilar). Configure o startup como `go build -o tako . && ./tako` se o egg permitir comandos de shell. Não use `go run main.go`: o pacote tem vários arquivos.
2. Se o host não permitir downloads, compile em outro computador: `CGO_ENABLED=0 GOOS=linux GOARCH=amd64 go build -o tako .` (use `arm64` para servidor ARM). Envie o binário, dê permissão de execução e inicie com `./tako`.
3. A API escuta em `0.0.0.0`, usando `SERVER_PORT` da alocação, depois `PORT`, depois `8080`. Confira `http://HOST:PORTA/health` e `/docs/`. Para acesso público configure HTTPS e encaminhamento WebSocket no proxy da hospedagem.
4. Preserve `tako.json` e `uploads/` entre atualizações. Configure as variáveis pelo egg, não por `.env`. Não configure `DATABASE_URL` com MySQL/MariaDB: use PostgreSQL acessível pela rede ou deixe vazio para armazenamento local. Redis é opcional. Não publique `METRICS_ADDR` na alocação da API.

## 1. Preparar o cliente

- Execute `go run .` na raiz com Go 1.24+ ou `docker compose up --build` com `POSTGRES_PASSWORD` definido. O servidor escuta na porta 8080. `GET /health` → `{"status":"up"}` verifica o processo, não o banco ou SMTP.
- Use uma origem configurável, sem `/v1` no final. Em celular físico, use um host HTTPS acessível ao aparelho, não o endereço de loopback do telefone. No navegador use a mesma origem ou um proxy reverso que encaminhe `/v1/` e suporte upgrade WebSocket; a API não configura CORS entre origens.
- Corpos JSON UTF-8 de até 16 KiB com `Content-Type: application/json`. Para operações sem corpo, não envie campos. Exceto nas rotas públicas indicadas na referência, use `Authorization: Bearer <token>`. Nunca coloque tokens em URLs, logs ou notificações. IDs de usuário, canal, comunidade, dispositivo e arquivo são strings opacas. O ID da mensagem é inteiro e local ao canal. Datas em RFC 3339; converta para o fuso do aparelho.
- Os exemplos usam valores fictícios. Não registre e-mail real antes de configurar o servidor SMTP. A API não tem rotas públicas de administração global.

### Primeiro percurso sem SMTP

```sh
BASE=http://localhost:8080
# Requer curl e jq. Não ative rastreamento de comandos com tokens reais.
TOKEN=$(curl -fsS "$BASE/v1/guests" -H 'Content-Type: application/json' \
  -d '{"name":"Lia","device":"Celular"}' | jq -r .token)
curl -fsS "$BASE/v1/me" -H "Authorization: Bearer $TOKEN"
curl -fsS "$BASE/v1/channels/geral/messages" -H "Authorization: Bearer $TOKEN" \
  -H 'Content-Type: application/json' -d '{"text":"Olá, Tako!"}'
curl -fsS "$BASE/v1/channels/geral/messages?after=0" -H "Authorization: Bearer $TOKEN"
```

<a id="conta"></a>

## 2. Conta, entrada e sessões

`POST /v1/register` recebe `name` (1–32 caracteres), `handle` (3–24 letras ASCII, números ou `_`, convertido em minúsculas), `password` (10–256 **bytes**, não só espaços), `email` opcional e `device` opcional (até 100 bytes). Não remova espaços da senha.

```json
{"name":"Lia","handle":"lia_91","email":"lia@example.org","password":"senha-de-exemplo","device":"Tablet"}
```

- **201** sem e-mail: a resposta já é uma sessão. **202** com `verification_required:true`: abra a confirmação. Envie `POST /v1/verify` com `{"email":"lia@example.org","code":"CODIGO"}`. Depois faça login. Reenvio: `POST /v1/resend` com `email`. O reenvio manual substitui todos os códigos anteriores. Cada código dura 20 minutos. `202` não garante entrega SMTP.
- `POST /v1/login`: envie `password` e **um** de `handle` ou `email`. Com 2FA, inclua `otp` como string, mantendo zeros à esquerda. `401` com `OTP necessário` pede segunda etapa, `403` com `Confirme o e-mail` pede confirmação. Não execute refresh em erros de login.

**Login pendente:** com senha correta, o `403` abaixo não significa indisponibilidade. Abra a tela de confirmação em vez de repetir o login ou chamar `/resend` automaticamente. `resend_queued` indica se esta tentativa iniciou envio assíncrono, não entrega. `retry_after` informa em segundos quando um login poderá solicitar o próximo envio automático. O código do cadastro ou último reenvio manual continua válido junto com o último código automático até expirar. Confirmar qualquer um invalida ambos. Credenciais incorretas não disparam e-mail.

```json
{"error":"Confirme o e-mail","verification_required":true,"resend_queued":true,"retry_after":60}
```

Para diagnosticar: `docker compose logs --since=10m api | grep SMTP`. A etapa e o código SMTP ajudam a distinguir DNS, conexão, STARTTLS, autenticação e recusa de destinatário. Aceitação pelo servidor não garante chegada à caixa de entrada. Se aceito e não recebido, consulte spam, devoluções e rastreamento do provedor.
- `POST /v1/guests` cria outra identidade a cada chamada, sem senha. Não confunda nome de exibição com identificador único. Convidados não acessam a gestão de segurança e dispositivos.

### Resposta de sessão (201)

```json
{
  "token":"ACESSO",
  "refresh_token":"RENOVACAO",
  "expires_at":"2026-12-18T15:00:00Z",
  "device_id":"DISPOSITIVO",
  "user":{"id":"U1","name":"Lia","handle":"lia_91"}
}
```

Guarde a sessão em armazenamento protegido do sistema. O acesso dura 24 horas ou até o processo reiniciar. O refresh persiste e vale 30 dias após cada renovação. Quando faltar menos de 30 segundos ou houver 401 numa rota protegida por expiração, faça **uma única** chamada compartilhada `POST /v1/refresh` com `{"refresh_token":"RENOVACAO"}`. Substitua o par inteiro atomicamente, reabra sockets e repita a requisição uma vez. O par anterior não volta a funcionar. Se o refresh for recusado, limpe o estado e peça login. Nunca tente um segundo refresh paralelo. Em timeout de escrita, verifique o estado antes de reenviar; não há chave de idempotência.

`GET /v1/devices` lista rótulos fornecidos pelo cliente, não aparelhos verificados. Compare `current` para sinalizar o atual. `DELETE /v1/devices/{device}` revoga um; `DELETE /v1/session` sai do atual. No logout feche sockets e descarte sessão, caches privados e tarefas pendentes.

### Exemplo web (mesma origem)

```js
import { takoClient } from '/client.mjs';
let sessao = await obterSessaoDoAplicativo(); // função do seu aplicativo
const api = takoClient(sessao, async nova => {
  sessao = nova;
  await salvarSessaoDoAplicativo(nova); // persistir de forma segura
});
const resposta = await api('/v1/channels/geral/messages', 'POST', {text: 'Oi'});
const corpo = await resposta.json();
if (!resposta.ok) throw Error(corpo.error);
```

O módulo retorna `Response`, serializa corpos JSON e coordena chamadas concorrentes na mesma instância. Use `fetch` direto para login, upload binário e operações que exigem tratamento específico de 401. Coordene abas e sockets no aplicativo. O módulo não substitui o armazenamento seguro.

### Páginas de confirmação e recuperação

Abra `/esqueci-senha` para pedir o código informando apenas o e-mail. Quem já tem um código pode abrir `/redefinir-senha` diretamente.

Com SMTP e `PUBLIC_URL` configurados, a confirmação de cadastro, o vínculo e o reenvio usam `GET /confirmar-email`; a recuperação usa `GET /redefinir-senha`. A mensagem inclui HTML, alternativa em texto e código manual. Sem `PUBLIC_URL`, o e-mail só oferece o código. Os links carregam e-mail e código no fragmento após `#`, não na consulta HTTP. Não compartilhe esses links. A página remove o fragmento do histórico e só envia o código após ação explícita, para evitar que leitores automáticos consumam o link. Abrir diretamente a página também permite digitação manual. O formulário usa `/v1/verify` ou `/v1/reset`, respeita o segundo fator e permite pedir outro código. Após sucesso, volte ao app para login. O proxy deve encaminhar essas duas páginas à API, além de `/v1/`.

### Recuperação e 2FA

1. `GET /v1/security` retorna `email`, `verified`, `two_factor`. Para conta antiga sem e-mail confirmado, `POST /v1/email` com `email`, `password` e `otp` se ativo; confirme em `/verify`.
2. `POST /v1/forgot` com `email` retorna 202 mesmo sem usuário. `POST /v1/reset` com `email`, `code`, **nova** `password` e `otp` quando ativo encerra todas as sessões. Recuperação exige e-mail verificado.
3. `POST /v1/2fa/setup` com `password` retorna `uri` para gerar QR **localmente** e `secret` para configuração manual. Não envie esses dados para serviço de QR externo. Até 10 minutos depois, envie `POST /v1/2fa/enable` com `{"otp":"012345"}`. Mostre os oito `recovery_codes` uma só vez e peça novo login. `POST /v1/2fa/disable` exige `password` e `otp` e também encerra sessões.
4. TOTP SHA-1, seis dígitos, intervalo de 30 s. Códigos usados não se repetem. Cada código de emergência substitui um OTP uma única vez. Não há desbloqueio automático sem o segundo fator.

<a id="social"></a>

## 3. Telas de perfil, amigos e comunidades

| Tela | Ação do app |
|---|---|
| Perfil | Leia `GET /v1/me` e envie **somente alterações** no `PATCH /v1/me`. E-mail não é público. |
| Amigos | `GET /v1/friends` separa `incoming`, `outgoing`, `friends`. `POST /v1/friends/{user}` solicita ou aceita; `DELETE` cancela ou remove. Use o ID do usuário, não o handle. |
| Bloqueios | `PUT /v1/blocks/{user}` remove amizade e restringe DMs, consulta direta do perfil e sinalização. Não oculta mensagens de canais públicos. Desbloquear não refaz amizade. |
| DMs | `POST /v1/dm/{user}` retorna canal existente (200) ou novo (201). `POST /v1/groups` com `{"name":"Equipe","participants":["U2","U3"]}` cria conversa de 3–10 pessoas. Não inclua o autor. Demais participantes precisam ser amigos do autor; não pode haver bloqueio entre pares. O grupo é fixo. |
| Comunidades | `POST /v1/communities` com `name`. Convites de uso único: `POST /v1/communities/{group}/invites` → `code`, depois `POST /v1/join/{code}`. `roles` associa IDs a cargos. |
| Canais | `GET /v1/channels` inclui DMs (`participants`), canais de comunidade (`community`) e públicos. `POST /v1/channels` com `name` (1–48), `mood` (1–20), `category` opcional (64 bytes), `community` e `minimum` opcionais. Sem comunidade é pessoal, visível só ao criador. Apenas o `geral` global continua compartilhado. Canais antigos sem comunidade nem dono ficam indisponíveis (dados preservados). Não presuma ordem nas listagens. |

### Seguir, amizade e selos

`PUT /v1/users/{user}/follow` segue uma conta sem solicitar amizade. `DELETE` no mesmo caminho desfaz. `DELETE /v1/me/followers/{user}` remove alguém da sua lista. Contas registradas apenas. Seguir não abre a DM, não autoriza chamadas e não exige reciprocidade. Amizade continua sendo um pedido aceito pelas duas pessoas e não cria follows. Bloquear desfaz os dois tipos de relação. Um novo follow gera aviso `follow`.

`GET /v1/users/{user}/relationship` responde `{"following":true,"follows_you":false,"friends":false}`. Para listar, use `/v1/users/{user}/followers?offset=0` ou `/following?offset=0`, avance de 50 em 50. Não aparecem perfis bloqueados. Não há aprovação para seguir contas privadas nesta versão.

O objeto de perfil traz `followers_count`, `following_count`, `verified` e `founder`. O primeiro selo é de alcance, não verificação de identidade ou e-mail: ativo com **100.000 seguidores atuais** ou mais, removido abaixo da meta. Fundador depende só de `TAKO_FOUNDERS`. Os dois podem coexistir. Não aceite esses campos em edições. Renderize os ícones no app conforme os booleanos, usando o perfil atualizado por ID, não a cópia histórica do autor. O perfil inclui `founder_icon` e/ou `verified_icon` apenas quando o respectivo selo está ativo. São caminhos relativos à origem HTTPS, sem acrescentar `/v1` de novo. Os PNGs transparentes de 256 × 256 são públicos e têm cache de 24 horas. O app deve exibi-los ao lado do nome conforme os indicadores, nunca pelo simples acesso à imagem.

| Arte | Campo do perfil | Caminho |
|---|---|---|
| <img src="badges/dono.png" width="48" alt="Fundador"> Fundador | `founder_icon` | `/v1/badges/founder.png` |
| <img src="badges/influencia.png" width="48" alt="Influência"> Influência | `verified_icon` | `/v1/badges/verified.png` |

### Gravação de voz no aplicativo

O app pede acesso ao microfone e grava localmente. Prefira M4A/AAC (`audio/mp4` com marca M4A/mp4), Ogg Opus (`audio/ogg`) ou WebM Opus (`audio/webm`). Envie bytes em `POST /v1/channels/{id}/files` com o tipo correto, até 8 MiB. Use o ID do arquivo retornado em `POST /v1/channels/{id}/messages`:

```json
{"kind":"voice","duration_ms":4200,"attachment":"ID_DO_AUDIO"}
```

A resposta e os eventos contêm `attachment` e `voice` com `duration_ms`, `type` e `size`. A duração declarada pelo cliente deve estar entre 1 e 600000 ms. O servidor identifica o contêiner por assinatura; não valida o áudio completo, não mede a duração real nem transcodifica. Não combine com enquetes ou stickers. Para reprodução use `GET /v1/files/{file}` com Bearer e um player nativo. Não exponha o token em URLs.

### Privacidade e criptografia

HTTPS/WSS protege o transporte. DMs individuais e em grupo restringem acesso aos participantes; não há criptografia ponta a ponta. O servidor acessa o conteúdo para processamento e busca. Sem `TAKO_DATA_KEY`, não há criptografia adicional em repouso. Para ativar, **pare escritas e faça backup antes da primeira ativação**. Gere uma única chave aleatória de 32 bytes em hex e mantenha uma cópia protegida fora da VM. Não a altere ou remova sem migração: perder a chave impede ler os dados. Não use versões antigas após ativação.

Com a chave, o PostgreSQL converte os registros de mensagens existentes na inicialização e cifra os novos com AES-256-GCM, vinculando canal e ID. Dados sociais e metadados do PostgreSQL ficam fora dessa camada. No modo local o arquivo `tako.json` inteiro passa a conter bytes cifrados. **Novos** anexos de DMs, inclusive voz, são cifrados antes de ir ao disco ou S3; arquivos antigos e backups anteriores não são recifrados. Configure proteção separada dos backups. O limite prático de escala continua sendo o carregamento integral do estado; o selo de 100 mil não implica teste de capacidade.

### Mensagens privadas no aplicativo

1. Abra ou recupere a conversa com `POST /v1/dm/{user}` (ID do amigo). A resposta é um canal com `id` e `participants`. Para um grupo, use `POST /v1/groups`. Em seguida use o **ID do canal**, não o do amigo, nas rotas de mensagens.
2. `GET /v1/conversations` retorna uma lista de objetos com `channel`, `members` (inclui o próprio usuário), `last_message` (última não removida ou `null`), `unread`, `muted` e `read_through` (mapa de ID de participante para último ID lido). DMs mais recentes primeiro. `GET /v1/dms` permanece disponível na versão simples. O servidor restringe o acesso, mas as mensagens não têm criptografia ponta a ponta.
3. `POST /v1/channels/{id}/messages` com `{"text":"Oi!"}` envia na DM. `GET /v1/channels/{id}/messages?after=0` recupera o histórico. Anexos, respostas, edições e reações usam a mesma API do chat. Após exibir, envie `POST /v1/channels/{id}/read` com `{"through":12}`. Só marque uma mensagem como lida pelo outro participante se o cursor dele alcançar o ID dela.
4. Mantenha **um WebSocket pessoal** em `/v1/events` mesmo fora da conversa. Primeiro frame `{"token":"ACESSO"}`; aguarde `{"type":"ready"}`. Depois disso o canal é só de recebimento. `dm.message` traz `data.channel` e `data.message` (inclusive edições e remoções), `dm.read` traz `data.channel`, `data.user`, `data.through`, e `call` traz o objeto da ligação em `data`. Atualize por ID sem duplicar eventos do socket de canal. Após reconectar consulte `/v1/conversations` e `/v1/calls?active=1` para recuperar o estado. Para digitação e sinalização use o socket do canal.

### Ligações individuais no app

- `POST /v1/dms/{id}/calls` com `{"kind":"audio"}` ou `{"kind":"video"}` inicia uma chamada entre amigos. Retorna 201 com `id`, `caller`, `callee`, `channel`, `kind`, `state`, `created_at`, `expires_at`. Só uma ligação por participante (`409` se ocupado). Até seis tentativas por minuto por autor.
- Em `ringing`, toque apenas no aparelho de `callee`. Sem resposta em 45 segundos muda para `missed`. Só o destinatário pode enviar `POST /v1/calls/{call}/accept` ou `/decline` (sem corpo). O chamador cancela com `/end`. Pare de tocar em todos os aparelhos ao receber `active`, `cancelled`, `declined`, `missed` ou `ended`.
- Em `active`, cada lado pode obter seu próprio token em `POST /v1/calls/{call}/meeting` para uma sala LiveKit isolada. `503` indica falta de configuração. Alternativamente implemente WebRTC direto no cliente com `signal` no canal privado após aceite; inclua o ID da ligação no payload e confira o remetente. Nunca abra microfone ou câmera sem consentimento. O aceite sinaliza intenção, não confirma conexão de mídia.
- Ambos podem desligar com `POST /v1/calls/{call}/end`. Ao receber fim ou bloqueio, o app deve desconectar a mídia. Limite de estado ativo: 4 horas. O backend não remove participantes já conectados ao SFU. `GET /v1/calls` lista até 100 chamadas recentes. Consulte `/v1/calls/{call}` ao retomar o app. Ligações em grupo usam a sala de canal LiveKit, sem o fluxo de toque individual.
- Com FCM registrado e DM não silenciada, o aviso de ligação inclui `data.kind=incoming_call`, `data.call` e `data.channel`. Verifique o estado antes de exibir uma chamada atrasada. Não é garantia de toque com o app fechado. Interface de chamada, permissão de notificações, áudio e integração nativa em segundo plano dependem do cliente Android/iOS.

### Integração da tela de edição de perfil no app

Use `Authorization: Bearer <token>` em todas as chamadas, inclusive na leitura das imagens. `GET /v1/me` retorna os dados atuais, `GET /v1/users/{user}` retorna o perfil de outra pessoa pelo ID. `PATCH /v1/me` aceita um objeto JSON com pelo menos um campo. Exemplo:

```json
{"name":"Lia","username":"lia_91","bio":"Arte e música 🎧","status":"Editando um vídeo","pronouns":"ela/dela","accent":"#745CFA","website":"https://example.org"}
```

- `name`: 1–32 caracteres. `bio`: até 500. `status`: até 120. `pronouns`: até 40. `accent`: `#RRGGBB`. `website`: HTTPS, até 512 bytes. Envie `""` para limpar um campo opcional. Campos omitidos são preservados. `created_at` é somente leitura em UTC e pode faltar em contas antigas.
- Username: envie `handle` **ou** `username`, nunca ambos. O retorno, cadastro, login e busca usam o nome canônico `handle`. São 3–24 letras ASCII, dígitos ou `_`, normalizados para minúsculas. A mudança preserva o ID, senha, sessões, amizades e cargos. Atualize o handle salvo para o próximo login. O anterior fica disponível. Convidados não podem definir handle. `409` significa ocupado; nenhuma outra alteração do PATCH é aplicada nesse caso. Use o ID como chave, nunca o username.
- Para avatar e banner, envie **bytes puros** da galeria, sem JSON, base64 ou multipart. `PUT /v1/me/avatar` (4 MiB) e `PUT /v1/me/banner` (8 MiB) aceitam PNG ou JPEG, até 4096 px por lado e 8 milhões de pixels. Oriente, redimensione e recorte no aplicativo antes do envio. O servidor decodifica e recodifica a imagem, sem preservar EXIF. Erros: `413` tamanho, `415` formato, `400` imagem corrompida. Remova com `DELETE` no mesmo caminho. O armazenamento segue a configuração local ou S3. As referências legadas em JSON ainda são aceitas até o primeiro upload, mas não use PATCH para sobrescrever imagens gerenciadas.
- Cada alteração retorna **200 e o perfil atualizado**. Ao salvar texto e imagens, trate cada chamada como uma operação independente. O campo `avatar` ou `banner` passa a conter um caminho como `/v1/users/U1/avatar?v=VERSAO`. Use a origem da API **sem** outro `/v1`, com Bearer, e armazene a imagem em cache pela versão. Nunca encaminhe Bearer a URLs externas. Se o campo faltar, exiba o padrão. Se uma versão antiga retornar 404, atualize o perfil pelo ID. Mensagens antigas contêm uma cópia do autor da época.

Exemplo de requisições HTTP para o cliente mobile:

```http
PATCH /v1/me HTTP/1.1
Authorization: Bearer TOKEN
Content-Type: application/json

{"bio":"Nova biografia"}
```

```http
PUT /v1/me/avatar HTTP/1.1
Authorization: Bearer TOKEN
Content-Type: image/jpeg

<bytes da imagem>
```

Hierarquia: `owner > admin > moderator > member`. Só o dono altera cargos e transfere a propriedade; precisa transferir antes de sair. Admin/dono criam canais e convites e podem desbanir. Moderadores ou superiores podem consultar denúncias e auditoria, expulsar/banir membros inferiores, fixar e remover mensagens da comunidade. Atribua `minimum` só em comunidades e nunca acima do próprio cargo. Em caso de perda de acesso, descarte a visão local do canal e atualize a lista. As rotas de moderação estão em [todas as rotas](#rotas).

<a id="mensagens"></a>

## 4. Histórico, envio e sincronização

Use `/v1/channels/{id}` como prefixo. Exemplo de `POST /messages` e resposta **201**:

```json
{"text":"@kai qual horário?","options":["15h","16h"],"reply_to":5}
```
```json
{"id":6,"author":{"id":"U1","name":"Lia"},"text":"@kai qual horário?","sent_at":"2026-12-17T13:25:00Z","reply_to":5,"poll":{"options":["15h","16h"],"votes":{},"closed":false}}
```

- Envie texto de até 2.000 caracteres, `sticker` de até 64 bytes ou ID de `attachment`. Texto é conteúdo do usuário, não HTML confiável. `author` é uma cópia do perfil no envio. `reply_to` deve referenciar mensagem não apagada no mesmo canal.
- `GET /messages?after=0` retorna até 100 mensagens crescentes. Avance pelo último ID **contíguo**, não pelo número de itens. `wait=1` aguarda até 20 s quando não há novidade; configure timeout maior. Sem WebSocket, repita mantendo o cursor se vier `[]`. Long polling não reproduz edições antigas.
- Com WebSocket, abra o socket primeiro, acumule eventos enquanto carrega as páginas e depois aplique os eventos ordenados. Use `(canal,id)` como chave única, inclusive ao receber o próprio envio. Após uma interrupção recarregue o histórico relevante: `after` não é um cursor de mudanças. Sem versão por mensagem, em caso de conflito consulte novamente o servidor.
- `PATCH /messages/{number}` com `text` altera só texto próprio. Mensagem removida mantém ID e `deleted:true`; esconda autor, texto e anexos no cliente. `POST /messages/{number}/reactions` com `emoji` alterna reação; não repita automaticamente. `reactions` mapeia emoji a IDs. `pin` exige moderação ou DM; `star` é privado. Busca `/search?q=hora&pinned=1&starred=1` combina filtros opcionais, no máximo 100 mais recentes.
- `GET /messages/{number}/thread?after=0` retorna raiz e respostas aninhadas em ordem de ID, até 100 por página. Mostre a árvore usando `reply_to`. Não há sala nem WebSocket independente para a thread.
- Enquete: texto obrigatório e `options` com 2–10 opções distintas de até 80 caracteres. `PUT /messages/{number}/vote` com `{"choice":0}` registra ou troca o voto; `DELETE` retira. **Votos públicos** em `poll.votes` por ID, índice iniciado em zero. `PUT /messages/{number}/close` pelo autor encerra definitivamente. A pergunta não pode ser editada.

### Anexos

Envie bytes brutos, **não multipart e não base64**. Até 8 MiB, tipos de imagem, áudio, vídeo e PDF reconhecidos pelo servidor. O `id` vem no topo da resposta. Depois envie a mensagem pelo mesmo usuário e canal.

```js
const headers = {Authorization: `Bearer ${sessao.token}`};
const base = '/v1/channels/geral';
const upload = await fetch(base + '/files', {method:'POST', headers, body:arquivo});
const meta = await upload.json();
if (!upload.ok) throw Error(meta.error);
const envio = await api(base + '/messages', 'POST', {attachment: meta.id});
if (!envio.ok) throw Error((await envio.json()).error);
```

Baixe via `GET /v1/files/{file}` com Bearer e leia como bytes, não JSON. Em navegador crie URL de objeto local e revogue após uso. A permissão é do canal; apagar a mensagem não remove o arquivo. Não há análise antivírus ou limpeza automática.

<a id="realtime"></a>

## 5. WebSocket, digitação e chamadas

Abra `wss://SEU_HOST/v1/channels/{id}/live` (em desenvolvimento sem TLS: `ws`). Um socket por canal ativo. Primeiro frame em até **8 s**: `{"token":"ACESSO"}`. Não há Bearer na URL. O primeiro `presence` confirma a entrada. Limite de 64 KiB por frame recebido. Responda aos pings pelo protocolo (automático em navegadores). O servidor pode fechar conexões lentas, expiradas ou sem acesso.

| Evento | Cliente envia | Cliente recebe |
|---|---|---|
| Presença | — | `{"type":"presence","data":{"U1":true,"U2":true}}` substitui a lista do canal |
| Digitação | `{"type":"typing"}` | `{"type":"typing","data":"U2"}`; expire o indicador localmente |
| Mensagem | Use REST | `{"type":"message","data":...}` contém a mensagem completa, inclusive alterações |
| WebRTC | `{"type":"signal","to":"U2","data":{"sdp":{}}}` | `{"type":"signal","data":{"from":"U1","payload":{"sdp":{}}}}` |

Para voz/vídeo consulte `/call`: exemplo 1:1 com `sdp`, `ice` e `end` enviados dentro de `data`. Solicite consentimento antes de abrir microfone, câmera ou tela. A demonstração substitui a câmera pela tela durante uma chamada de vídeo. Esta demonstração direta não usa SFU ou TURN e não entrega sinais offline. Para grupos use a integração LiveKit abaixo. Reconecte com espera crescente e aleatoriedade; valide a sessão e o acesso antes de tentar novamente. Nunca abra loops de reconexão após logout.

## 6. Contadores e notificações

`GET /v1/inbox` e `GET /v1/pulse` retornam mapas de ID de canal para número. Ausente significa zero. Inbox não conta mensagens próprias ou removidas; Pulse mede movimento nos últimos 15 minutos. Quando a mensagem estiver visível, `POST /v1/channels/{id}/read` com `{"through":6}` avança a leitura e dispensa os avisos desse canal até o ID. Não é confirmação individual pública.

`GET /v1/notifications` retorna até 100 avisos recentes (`dm`, `reply`, `mention`, `friend_request`, `friend_accepted`). Menções usam `@handle` separado por espaços. `DELETE /v1/notifications/{notice}` dispensa uma. `PUT`/`DELETE /v1/channels/{id}/mute` silencia/reativa avisos futuros. Atualize ao abrir a tela e ao voltar ao primeiro plano; o push opcional via Firebase é apenas um aviso para atualizar essa lista.

## 7. Erros, limites e testes de aceitação

Erros dos handlers HTTP normalmente têm `{"error":"mensagem"}`. Verifique status e tipo de conteúdo antes do parse: rota inexistente, método incorreto, upgrade WS ou falha do proxy podem devolver texto. Algumas respostas de sucesso são números ou `true`, não objetos.

| Status | Ação do aplicativo |
|---|---|
| 400 | Corrija campos, código ou cursor. Depois de trocar conta ou canal, não reutilize cursor de outro histórico. |
| 401 | Diferencie credenciais/OTP incorretos de sessão vencida. Renovar só quando apropriado. |
| 403 / 404 | Sem permissão, e-mail pendente ou recurso indisponível. Não deduza existência de canais privados. |
| 409 | Conflito de nome, estado da enquete ou alteração concorrente. Atualize a tela. |
| 413 / 415 | Arquivo vazio, grande demais ou tipo não reconhecido. |
| 429 | Pause até um minuto. Desabilite botões de reenvio e evite múltiplas chamadas em paralelo. |
| 500 / 503 | Indisponibilidade interna, persistência ou SMTP. Preserve rascunhos e não duplique envios. |

Limites por minuto em memória: autenticação 60 por IP direto, 8 por operação/identificador nas operações de conta elegíveis; gravações sociais 120 por usuário; uploads 10 por usuário, 60 globais. Atrás de proxy o IP observado pode ser compartilhado.

**Antes de publicar o app**, teste duas contas e um terceiro sem permissão: registro/OTP, reinício e refresh concorrente, logout remoto, reconexão com mais de 100 mensagens, banimento com socket aberto, upload privado, votos e exclusão, perda de rede e retomada. SMTP real, push, chamadas entre redes distintas e comportamento em dispositivos físicos precisam de validação própria. O backend atual usa uma única instância; não trate a documentação como garantia de capacidade ou SLA.

<a id="servicos"></a>

## 8. Integrações, permissões e administração

### Cargos personalizados

O dono envia `POST /v1/communities/{group}/roles` com `{"name":"Guia","base":"moderator","color":"#47D4B2"}`. O retorno 201 contém `id` e `role`. Atribua esse ID com `PUT /v1/communities/{group}/roles/{user}` e `{"role":"ID_DO_CARGO"}`. `GET /v1/communities` inclui o dicionário `custom` com nome, cor e base de cada cargo; `roles` associa usuários a IDs ou cargos fixos. A base aceita `member`, `moderator` ou `admin`, nunca `owner`. `minimum` também aceita o ID personalizado e compara **níveis**, não exclusividade por cargo. Não há permissões individuais por ação. Atribuir base `admin` concede todos os poderes de admin da comunidade.

### Painel de moderação global

Cadastre uma conta, copie o `id` de `GET /v1/me`, configure `TAKO_ADMINS` e reinicie a API. Abra `/docs/admin.html` e entre com handle, senha e OTP se necessário. A página é pública, os dados não: privilégios globais são independentes do cargo em comunidades. O painel lê `GET /v1/admin/stats` e `GET /v1/admin/reports`. A resposta de denúncias é um mapa por ID. `DELETE /v1/admin/reports/{report}` retira uma denúncia da fila e registra a resolução na auditoria da comunidade, sem banir o alvo. Use **Sair** para invalidar a sessão.

### Salas de voz e vídeo via LiveKit

Use um projeto LiveKit ou servidor próprio com TLS. Não distribua a chave de API nem o segredo no cliente. O app instala o SDK LiveKit da plataforma e solicita `POST /v1/channels/{id}/meeting` sem corpo, com Bearer. O backend verifica acesso ao canal e assina um JWT HS256 restrito à sala, com identidade do usuário e prazo de entrada de cinco minutos. Exemplo web com `livekit-client` instalado no app:

```js
import { Room, RoomEvent } from 'livekit-client';
const res = await api(`/v1/channels/${encodeURIComponent(channelId)}/meeting`, 'POST');
const grant = await res.json();
if (!res.ok) throw Error(grant.error);
const room = new Room();
room.on(RoomEvent.TrackSubscribed, track => document.body.append(track.attach()));
room.on(RoomEvent.TrackUnsubscribed, track => track.detach().forEach(el => el.remove()));
await room.connect(grant.url, grant.token);
// Somente após consentimento do usuário:
await room.localParticipant.setMicrophoneEnabled(true);
// Em um clique: await room.localParticipant.setScreenShareEnabled(true);
// Ao sair: await room.disconnect();
```

Cada participante solicita seu próprio token. A mídia passa pelo LiveKit, não pelo Go. O SDK precisa tratar desconexão e permissões do sistema. O vencimento limita novas entradas, não expulsa quem já está na sala. Banimento no Tako não remove automaticamente uma conexão LiveKit já estabelecida. O Compose não instala SFU/TURN.

### Firebase Cloud Messaging (FCM HTTP v1)

Habilite o serviço no projeto Firebase. No Compose, monte `./secrets/firebase.json` através do diretório já configurado e defina `FCM_CREDENTIALS=/run/tako/firebase.json`. Garanta leitura pelo UID 10001. A conta de serviço deve poder enviar mensagens ao projeto. Fora do Compose use o caminho local. O arquivo nunca pertence ao app.

1. Configure o SDK Firebase Messaging no aplicativo; para iOS configure também APNs no Firebase. Solicite permissão no dispositivo.
2. Após login e sempre que o SDK renovar o registro, envie `PUT /v1/push` com `{"token":"TOKEN_DO_SDK_FCM"}` e o Bearer do Tako. O corpo contém o **registro FCM**, não o token da sessão. A rotação da sessão preserva o registro do dispositivo.
3. O push contém título e texto genéricos e `data.notice` e `data.kind`. Ao abrir, valide a sessão e consulte `/v1/notifications`; não trate a notificação como autorização de acesso.
4. `DELETE /v1/push` desativa no dispositivo. Logout ou revogação também remove o vínculo. Um registro por dispositivo. Uma resposta de sucesso ao registrar não valida a entrega pelo provedor.

#### Verificação ponta a ponta do push no Android

Na VM existente (Docker Compose com porta local 18765), coloque o arquivo administrativo em `/opt/tako/secrets/firebase.json` por transferência privada e execute `cd /opt/tako && bash tools/enable-fcm.sh` como administrador. O script pressupõe um diretório `secrets` exclusivo do Tako e UID 10001 no container. Ajusta permissões, valida o Compose, compila, preserva uma cópia privada do `.env` e recria apenas a API. Há uma breve interrupção.

O `google-services.json` é do aplicativo. O backend usa **outro arquivo**, o JSON de uma conta de serviço do mesmo projeto com permissão `cloudmessaging.messages.create` e Firebase Cloud Messaging API (HTTP v1) habilitada. Não coloque o arquivo administrativo no APK, repositório ou chat. Ao trocar o arquivo, recrie somente o serviço `api`. A validação local na inicialização verifica a leitura e estrutura da chave, não as permissões remotas. O restante do chat funciona sem FCM.

| Etapa | Resultado esperado |
|---|---|
| `GET /v1/push` com Bearer | `{"configured":true,"registered":false}` antes do registro. Não expõe o token. |
| `PUT /v1/push` com `token` do FCM | `200 true`. Depois `registered` deve ser `true`. |
| `POST /v1/push/test` sem corpo | `200 {"accepted":true}` se o FCM aceitar a mensagem para o próprio dispositivo. Não aceita destinatário ou texto livre. Até 3 tentativas/minuto por usuário. |
| Conferir dispositivo | Em primeiro plano, trate `kind=test` em `onMessageReceived`. Em segundo plano, confira a bandeja. `accepted` não confirma exibição nem permissão do Android. |

`409` indica dispositivo sem registro; `410` indica que o FCM retornou `UNREGISTERED`: obtenha um token atual do SDK e repita o PUT. O servidor descarta o registro expirado sem apagar um token novo. `503` indica configuração local inválida ou ausente; `502` pede verificar projeto, rede e permissão da conta no Firebase. Evite registrar os tokens no log.

Crie no Android os canais `tako_messages` (DM, menção e resposta), `tako_social` (amizade e seguidores), `tako_system` (teste e demais) e `tako_calls` (ligação exibida pelo próprio app). Para avisos de mensagem, `data.channel` é o ID do canal e `data.message` é o número da mensagem como string. Não enviamos o texto da conversa. Use o ID do aviso para deduplicar. O teste não cria entrada na central de notificações.

No Android, `incoming_call` é enviado como **dados de alta prioridade**, TTL de 45 segundos, sem `notification` automática. Implemente `FirebaseMessagingService` para confirmar a ligação com `GET /v1/calls/{call}` e exibir imediatamente uma notificação de chamada se ainda estiver tocando. O app precisa tratar `data.kind`, `data.call` e `data.channel`; não use `data.notice` neste evento. O tempo de chegada e o funcionamento com o app encerrado dependem do sistema. O servidor não configura o Firebase App Distribution, o Crashlytics nem a assinatura do APK; esses componentes pertencem ao app/CI.

### S3 ou MinIO

Crie o bucket privado e habilite leitura, criação e exclusão de objetos para a API. Use um endpoint compatível com endereçamento por caminho e assinatura AWS SigV4, por exemplo `https://s3.us-east-1.amazonaws.com` ou um MinIO da sua rede. Com `S3_ENDPOINT` preenchido, **novos** uploads vão ao bucket; anexos locais anteriores continuam locais. O aplicativo usa as mesmas rotas e nunca recebe credenciais S3. A API faz a leitura autenticada, sem URL pública. Não altere o bucket sem copiar os objetos. O backup do Compose não inclui o bucket; habilite proteção e cópia externas separadas.

### Webhook para bots

Defina `BOT_CHANNEL=geral`, `BOT_URL` e `BOT_SECRET` para encaminhar somente mensagens novas desse canal público. Não há encaminhamento de DMs ou comunidades privadas. O webhook recebe `POST` JSON com `type: "message.created"`, `channel` e `message`. Valide `X-Tako-Signature` no corpo bruto antes de processar: `sha256=` seguido do HMAC-SHA256 hexadecimal com `BOT_SECRET`. Elimine duplicatas por canal e ID; retorne 2xx. Não é uma plataforma de instalação de bots: respostas exigem uma conta com acesso à API. Se o bot responder no mesmo canal, ignore o ID do próprio autor para evitar ciclos.

FCM e webhook são disparados após persistência, sem fila durável nem novas tentativas automáticas. Até 16 entregas simultâneas; erros e excesso incrementam `tako_delivery_errors_total`. Não use esses eventos como única cópia dos dados.

<a id="operacao"></a>

## 9. Operação e testes

### Nginx e diagnóstico

Configure `proxy_set_header X-Real-IP $remote_addr;` no Nginx que recebe a conexão do cliente. Em Docker com porta publicada no loopback, o IP do proxy visto pelo container normalmente é o gateway da rede bridge. Confira com `docker inspect -f '{{range .NetworkSettings.Networks}}{{.Gateway}}{{end}}' "$(docker compose ps -q api)"` na instalação com uma única rede. Configure `TRUSTED_PROXY_IP` com esse IP apenas se o acesso ao backend passar pelo proxy confiável. Reconfira se recriar a rede. Se usar CDN, configure o IP real no Nginx somente para os proxies da CDN. Nunca confie em cabeçalhos de clientes diretos.

`/health` verifica o processo, não depende do Redis. Consulte `docker compose logs --since=30m api` para 429 (limite, observe `Retry-After`), 503 (dependência ou gravação) e falhas SMTP. Compare com o log de erros do Nginx para 502/504 e `docker compose ps` para reinícios. Atualizar a API com apenas uma instância interrompe conexões brevemente. Um 401 após reinício pede renovação da sessão, não significa servidor offline.

### Redis, Prometheus e Grafana

O Redis adiciona um teto compartilhado de 600 chamadas `/v1/` por IP direto em 60 segundos, além dos limites locais. A janela começa na primeira chamada; se o Redis não responder, o gateway usa um contador local independente e tenta o Redis novamente após 10 s. A troca de contador não preserva o saldo da janela. Use apenas em rede privada: este cliente usa Redis TCP sem TLS/autenticação. A presença WebSocket e as sessões de acesso continuam locais. Este recurso não habilita múltiplos escritores.

Defina uma senha forte em `GRAFANA_PASSWORD` **antes da primeira inicialização**. Execute `docker compose --profile monitor --profile backup up -d --build`. Abra `http://localhost:3000`, entre como `admin` e selecione **Tako API**. O Prometheus coleta `api:9091/metrics` a cada 15 s. O listener não tem autenticação: mantenha-o isolado. Acompanhe tráfego, WebSockets, contas, denúncias, mensagens e erros de entrega. O contador de mensagens inclui registros removidos. Os contadores em memória reiniciam com o processo.

### Validação

```sh
go vet ./...
go test -race ./...
node --test client.test.mjs
```

Para testar o limite compartilhado, defina `TAKO_TEST_REDIS` com o endereço de um Redis isolado. Para incluir a migração e o teste real de PostgreSQL defina `TAKO_TEST_DATABASE_URL` para uma base **descartável**. Os testes escrevem nela. Após modificar rotas, atualize `tools/contract.py`, execute `python3 tools/contract.py` e rode `go test ./...`. O gerador mantém a tabela abaixo e o OpenAPI sincronizados. O teste confere métodos e caminhos, não garante que cada resposta real corresponda ao schema. Proteja arquivos, backups e banco: contêm dados pessoais, registros de push e segredos TOTP sem criptografia adicional em repouso.

## Migração PostgreSQL v1 e operação

Pare a versão anterior antes de iniciar. Faça backup com `pg_dump -Fc -f tako.dump` usando as variáveis de conexão do PostgreSQL e copie `uploads/` separadamente. Valide a recuperação com `pg_restore --exit-on-error -d tako_restauracao tako.dump` em banco vazio separado. No Compose, os arquivos ficam no volume `media`, em `/data/uploads`. Guarde as cópias em local seguro fora do repositório. No modo local copie `tako.json` e `uploads/` com a API parada.

Na primeira abertura de um banco antigo, a API converte `tako_state.body` em registros por entidade em uma transação, limpa o snapshot e atualiza `schema_version`. Não reinicie a versão antiga nesse banco: para voltar restaure o backup pré-migração. As mensagens têm chave (canal, sequência) e referência ao canal. Os registros mantêm conteúdo JSON em `bytea`, incluindo campos compostos como cargos e reações. Não é um esquema totalmente normalizado. Um único escritor mantém todo o estado na RAM, com trava global e revisão otimista. Não execute réplicas simultâneas. `GET /health` indica processo ativo, não conectividade com dependências.

## Backup opcional com Compose

`docker compose --profile backup up -d --build` também inicia o serviço `backup`: executa `pg_dump` e arquiva o volume de mídia na inicialização e a cada 24 h. `docker compose run --rm -e BACKUP_LOOP=0 backup` executa uma vez. Diretório `backups/tako-<data UTC>/` com `database.dump`, `media.tar.gz` e `SHA256SUMS`. Verifique com `sha256sum -c SHA256SUMS` dentro da pasta. Restaure com `pg_restore --exit-on-error -d BASE_VAZIA database.dump` e `tar -xzf media.tar.gz -C DIRETORIO_VAZIO` antes de remontar o volume com permissões para UID 10001. Não há expurgo, criptografia ou cópia externa automática: monitore espaço, proteja os dados e faça testes periódicos. Para um ponto de restauração exato entre banco e mídia pause escritas durante a cópia.

<a id="rotas"></a>

## Foto de servidor e tipos de canal no Android

Use Bearer em todas as requisições. Após criar a comunidade, o app continua criando `#geral` uma única vez. Para enviar a foto, dono ou admin usa `PUT /v1/communities/{group}/icon` com bytes JPEG/PNG (até 4 MiB, 4096 px por lado e 8 MP, sem multipart). A resposta 200 contém `icon`, caminho relativo com `?v=`. Listagem e detalhe da comunidade também trazem esse campo quando há foto. Membros baixam via GET com o caminho completo, incluindo a versão. DELETE na mesma rota sem query retorna `{"icon":""}`; use iniciais quando ausente. A versão anterior deixa de funcionar.

`POST /v1/channels` aceita, por exemplo, `{"community":"ID","name":"Dúvidas","mood":"ajuda","category":"Suporte","minimum":"moderator","type":"forum"}`. Omita `minimum` para todos os membros. O tipo é fixo; `text` é o padrão, inclusive nos canais antigos. `forum` e `voice` exigem comunidade. DMs continuam identificadas por `participants`.

- **Fórum:** publique com `POST /v1/channels/{id}/messages` e `{"text":"Como entrar?"}` sem `reply_to`. Liste raízes não removidas com `GET /v1/channels/{id}/topics?after=0` (50 por página, avance pelo último `id`). Responda na mesma rota de publicação com `reply_to` numérico. Abra `GET /v1/channels/{id}/messages/{number}/thread` para ler a discussão. Não há título separado.
- **Voz:** chame `POST /v1/channels/{id}/meeting` sem corpo e conecte o SDK LiveKit com `url` e `token`, habilitando o microfone após permissão. Não use o fluxo de ligação DM. A sala mantém chat de apoio; o token não restringe a publicação a áudio. Sem LiveKit configurado a API retorna 503. Sair exige desconectar o SDK.

## Isolamento no Android e administração

Liste servidores em `/v1/communities`, seus canais em `/v1/communities/{group}/channels` e conversas privadas em `/v1/conversations`. Não use `geral` global para um servidor. Não misture listas nem caches entre contas. Ao receber 404 ou perder acesso, remova o canal da interface e do cache. `GET /v1/security` indica `admin` global (TAKO_ADMINS); isso não dá acesso a conversas nem cargo de servidor.

POST `/v1/channels` com `{"community":"ID","name":"equipe","mood":"trabalho","private":true,"allowed_users":["ID_MEMBRO"],"allowed_roles":["ID_CARGO"]}`: dono e administradores da comunidade, mais membros indicados por ID ou cargo exato. Listas vazias deixam apenas a gestão. Não combine `private` com `minimum`: para hierarquia use só `minimum:"moderator"`. PATCH `/v1/channels/{id}` com nome, mood e categoria atual e `private:true` substitui ambas as listas (omissão equivale a lista vazia); `private:false` abre a todos os membros e limpa restrições. Omitir os três campos mantém o acesso. A lista por ID volta a valer se alguém sair e reentrar. A alteração não derruba uma conexão de mídia LiveKit já aberta.

<!-- ROUTES -->
## Referência HTTP completa

`?` indica campo opcional. Corpos JSON, salvo os arquivos. Chaves são parâmetros do caminho. A rota WebSocket exige o token no primeiro frame.

### Páginas da conta

Método e rota | Autorização | Corpo ou consulta | Sucesso | Função
---|---|---|---|---
`GET /esqueci-senha` | Pública | — | 200 string | Solicitar código de recuperação por e-mail
`GET /confirmar-email` | Pública | — | 200 string | Página HTML de confirmação de e-mail
`GET /redefinir-senha` | Pública | — | 200 string | Página HTML de redefinição de senha

### Conta e sessão

Método e rota | Autorização | Corpo ou consulta | Sucesso | Função
---|---|---|---|---
`GET /health` | Pública | — | 200 {status} | Processo ativo, sem testar dependências
`POST /v1/guests` | Pública | name device? | 201 Session | Entrar como convidado
`POST /v1/register` | Pública | name handle password email? device? | 201 Session, 202 {verification_required} | Cadastrar; com e-mail exige confirmação
`POST /v1/login` | Pública | handle? email? password otp? device? | 201 Session, 403 {error, verification_required, resend_queued, retry_after} | Usar handle ou email. OTP se 2FA ativo. Reenvio automático se pendente
`POST /v1/refresh` | Pública | refresh_token | 201 Session | Renovar e substituir o par anterior
`POST /v1/email` | Bearer | email password otp? | 202 {accepted} | Vincular e-mail a conta sem endereço confirmado
`POST /v1/verify` | Pública | email code | 200 {ok} | Confirmar e-mail
`POST /v1/resend` | Pública | email | 202 {accepted} | Reenviar confirmação
`POST /v1/forgot` | Pública | email | 202 {accepted} | Solicitar recuperação
`POST /v1/reset` | Pública | email code password otp? | 200 {ok} | Trocar senha com código recebido e encerrar sessões
`GET /v1/security` | Bearer | — | 200 {admin, email, verified, two_factor} | Estado da segurança da conta
`POST /v1/2fa/setup` | Bearer | password | 200 {secret, uri} | Iniciar TOTP
`POST /v1/2fa/enable` | Bearer | otp | 200 {recovery_codes} | Ativar e mostrar códigos uma única vez
`POST /v1/2fa/disable` | Bearer | password otp | 200 {ok} | Desativar e encerrar sessões
`GET /v1/devices` | Bearer | — | 200 {id, device, current, expires_at}[] | Dispositivos renováveis
`DELETE /v1/devices/{device}` | Bearer | — | 200 {ok} | Revogar dispositivo
`DELETE /v1/session` | Bearer | — | 200 {ok} | Sair e invalidar renovação

### Pessoas e conversas privadas

Método e rota | Autorização | Corpo ou consulta | Sucesso | Função
---|---|---|---|---
`GET /v1/me` | Bearer | — | 200 User | Meu perfil
`PATCH /v1/me` | Bearer | name? handle? username? bio? status? pronouns? accent? website? avatar? banner? | 200 User | Editar só os campos enviados; handle ou username, nunca ambos
`GET /v1/users/{user}` | Bearer | — | 200 User | Consultar perfil pelo ID
`PUT /v1/me/avatar` | Bearer | binary | 200 User | Enviar avatar como JPEG ou PNG, até 4 MiB
`DELETE /v1/me/avatar` | Bearer | — | 200 User | Remover avatar
`GET /v1/users/{user}/avatar` | Bearer | query: v | 200 binário | Baixar avatar do perfil com Bearer
`PUT /v1/me/banner` | Bearer | binary | 200 User | Enviar banner como JPEG ou PNG, até 8 MiB
`DELETE /v1/me/banner` | Bearer | — | 200 User | Remover banner
`GET /v1/users/{user}/banner` | Bearer | query: v | 200 binário | Baixar banner do perfil com Bearer
`GET /v1/friends` | Bearer | — | 200 {friends, incoming, outgoing} | Amigos e pedidos
`POST /v1/friends/{user}` | Bearer | — | 200 {friends} | Pedir ou aceitar amizade
`DELETE /v1/friends/{user}` | Bearer | — | 200 boolean | Remover amizade ou cancelar pedido
`GET /v1/blocks` | Bearer | — | 200 string[] | IDs bloqueados
`PUT /v1/blocks/{user}` | Bearer | — | 200 boolean | Bloquear
`DELETE /v1/blocks/{user}` | Bearer | — | 200 boolean | Desbloquear
`POST /v1/dm/{user}` | Bearer | — | 201 Channel, 200 Channel | Abrir ou criar DM com amigo
`POST /v1/groups` | Bearer | name participants | 201 Channel | Criar conversa com 2 a 9 amigos além do autor

### Comunidades e moderação

Método e rota | Autorização | Corpo ou consulta | Sucesso | Função
---|---|---|---|---
`PUT /v1/communities/{group}/icon` | Bearer | binary | 200 {icon} | Dono/admin: PNG ou JPEG bruto até 4 MiB
`DELETE /v1/communities/{group}/icon` | Bearer | — | 200 {icon} | Dono/admin: remover foto
`GET /v1/communities/{group}/icon` | Bearer | query: v | 200 binário | Foto para membros
`GET /v1/communities` | Bearer | — | 200 Community[] | Minhas comunidades
`POST /v1/communities` | Bearer | name | 201 Community | Criar comunidade
`POST /v1/communities/{group}/invites` | Bearer | — | 201 {code} | Convite de uso único por admin ou dono
`POST /v1/join/{code}` | Bearer | — | 200 Community | Entrar por convite
`PUT /v1/communities/{group}/roles/{user}` | Bearer | role | 200 Community | Dono atribui admin, moderator, member ou ID de cargo personalizado
`GET /v1/communities/{group}/reports` | Bearer | — | 200 Record[] | Consultar denúncias
`GET /v1/communities/{group}/audit` | Bearer | — | 200 Record[] | Consultar auditoria
`POST /v1/communities/{group}/reports/{user}` | Bearer | reason | 201 boolean | Denunciar membro
`POST /v1/communities/{group}/kick/{user}` | Bearer | — | 200 boolean | Expulsar
`PUT /v1/communities/{group}/bans/{user}` | Bearer | — | 200 boolean | Banir
`DELETE /v1/communities/{group}/bans/{user}` | Bearer | — | 200 boolean | Desbanir
`POST /v1/communities/{group}/transfer/{user}` | Bearer | — | 200 boolean | Transferir propriedade
`DELETE /v1/communities/{group}/membership` | Bearer | — | 200 boolean | Sair da comunidade

### Canais e atividades

Método e rota | Autorização | Corpo ou consulta | Sucesso | Função
---|---|---|---|---
`GET /v1/channels` | Bearer | — | 200 Channel[] | Canais acessíveis e DMs
`POST /v1/channels` | Bearer | name mood community? category? minimum? type? private? allowed_users? allowed_roles? | 201 Channel | Criar canal pessoal ou de comunidade
`GET /v1/pulse` | Bearer | — | 200 mapa de integer | Mensagens nos últimos 15 minutos por canal
`GET /v1/inbox` | Bearer | — | 200 mapa de integer | Não lidas por canal
`GET /v1/notifications` | Bearer | — | 200 Notice[] | Últimos 100 avisos
`DELETE /v1/notifications/{notice}` | Bearer | — | 200 boolean | Dispensar aviso
`POST /v1/channels/{id}/read` | Bearer | through | 200 integer | Avançar cursor de leitura
`PUT /v1/channels/{id}/mute` | Bearer | — | 200 boolean | Silenciar avisos
`DELETE /v1/channels/{id}/mute` | Bearer | — | 200 boolean | Reativar avisos

### Chat e mídia

Método e rota | Autorização | Corpo ou consulta | Sucesso | Função
---|---|---|---|---
`GET /v1/channels/{id}/topics` | Bearer | query: after | 200 Message[] | Até 50 tópicos do fórum em ordem crescente
`GET /v1/channels/{id}/messages` | Bearer | query: after wait | 200 Message[] | Até 100 em ordem crescente. wait=1 espera até 20 s
`POST /v1/channels/{id}/messages` | Bearer | text? reply_to? attachment? sticker? options? kind? duration_ms? | 201 Message | Texto, figurinha ou anexo. Para enquetes inclua texto e opções
`GET /v1/channels/{id}/search` | Bearer | query: q pinned starred | 200 Message[] | Até 100 recentes. Use 1 nos filtros ativos
`PATCH /v1/channels/{id}/messages/{number}` | Bearer | text | 200 Message | Editar texto próprio
`DELETE /v1/channels/{id}/messages/{number}` | Bearer | — | 200 Message | Remover conteúdo mantendo o ID
`POST /v1/channels/{id}/messages/{number}/reactions` | Bearer | emoji | 200 Message | Alternar reação
`PUT /v1/channels/{id}/messages/{number}/pin` | Bearer | — | 200 Message | Adicionar fixação
`DELETE /v1/channels/{id}/messages/{number}/pin` | Bearer | — | 200 Message | Remover fixação
`PUT /v1/channels/{id}/messages/{number}/star` | Bearer | — | 200 boolean | Adicionar favorito privado
`DELETE /v1/channels/{id}/messages/{number}/star` | Bearer | — | 200 boolean | Remover favorito privado
`GET /v1/channels/{id}/messages/{number}/thread` | Bearer | query: after | 200 Message[] | Raiz e respostas descendentes, até 100
`PUT /v1/channels/{id}/messages/{number}/vote` | Bearer | choice | 200 Message | Votar ou trocar voto público, índice a partir de 0
`DELETE /v1/channels/{id}/messages/{number}/vote` | Bearer | — | 200 Message | Retirar voto
`PUT /v1/channels/{id}/messages/{number}/close` | Bearer | — | 200 Message | Autor encerra enquete
`POST /v1/channels/{id}/files` | Bearer | binary | 201 {id, file} | Enviar bytes crus, até 8 MiB
`GET /v1/files/{file}` | Bearer | — | 200 binário | Baixar arquivo do canal
`GET /v1/channels/{id}/live` | Pública | — | 101 Upgrade | WebSocket: envie token no primeiro frame em 8 s

### Integrações e administração

Método e rota | Autorização | Corpo ou consulta | Sucesso | Função
---|---|---|---|---
`POST /v1/channels/{id}/meeting` | Bearer | — | 200 {url, room, token, expires_at} | Obter autorização de entrada LiveKit para o canal
`POST /v1/communities/{group}/roles` | Bearer | name base color | 201 {id, role} | Dono cria cargo com cor hexadecimal e nível base
`GET /v1/push` | Bearer | — | 200 {configured, registered} | Configuração local e registro do dispositivo atual
`POST /v1/push/test` | Bearer | — | 200 {accepted} | Teste exclusivo para o próprio dispositivo; aceite não garante entrega
`PUT /v1/push` | Bearer | token | 200 boolean | Registrar token FCM neste dispositivo
`DELETE /v1/push` | Bearer | — | 200 boolean | Remover registro FCM
`GET /v1/admin/stats` | Bearer | — | 200 mapa de integer | Contadores globais para administradores
`GET /v1/admin/reports` | Bearer | — | 200 mapa de Record | Denúncias por ID
`DELETE /v1/admin/reports/{report}` | Bearer | — | 200 boolean | Resolver denúncia e registrar ação

### Diretório e gestão

Método e rota | Autorização | Corpo ou consulta | Sucesso | Função
---|---|---|---|---
`GET /v1/users/search` | Bearer | query: q | 200 User[] | Prefixo de handle, 3 a 24 caracteres, até 25 perfis
`GET /v1/friends/{user}` | Bearer | — | 200 {status} | Estado: none, incoming, outgoing ou friends
`GET /v1/dms` | Bearer | — | 200 Channel[] | Conversas privadas individuais e em grupo
`DELETE /v1/notifications` | Bearer | — | 200 boolean | Dispensar todos os meus avisos, inclusive além dos 100 exibidos
`GET /v1/me/mutes` | Bearer | — | 200 string[] | IDs dos canais silenciados acessíveis
`GET /v1/communities/{group}` | Bearer | — | 200 Community | Consultar comunidade da qual faço parte
`PATCH /v1/communities/{group}` | Bearer | name | 200 Community | Admin ou dono altera nome da comunidade
`GET /v1/communities/{group}/members` | Bearer | — | 200 User[] | Perfis de membros, sem bloqueados
`GET /v1/communities/{group}/channels` | Bearer | — | 200 Channel[] | Canais visíveis desta comunidade
`GET /v1/communities/{group}/invites` | Bearer | — | 200 string[] | Admin ou dono lista códigos ativos
`DELETE /v1/communities/{group}/invites/{code}` | Bearer | — | 200 boolean | Admin ou dono revoga convite
`GET /v1/communities/{group}/bans` | Bearer | — | 200 string[] | Admin ou dono lista IDs banidos
`GET /v1/channels/{id}` | Bearer | — | 200 Channel | Detalhes do canal
`PATCH /v1/channels/{id}` | Bearer | name mood category? private? allowed_users? allowed_roles? | 200 Channel | Admin ou dono edita canal da comunidade; omitir categoria limpa o campo
`GET /v1/channels/{id}/messages/{number}` | Bearer | — | 200 Message | Consultar uma mensagem, inclusive marcador de exclusão
`GET /v1/channels/{id}/online` | Bearer | — | 200 mapa de boolean | IDs com WebSocket ativo neste canal
`GET /v1/channels/{id}/read` | Bearer | — | 200 integer | Último ID lido por mim, zero se não marcado

### Conversas e ligações no aplicativo

Método e rota | Autorização | Corpo ou consulta | Sucesso | Função
---|---|---|---|---
`GET /v1/conversations` | Bearer | — | 200 Conversation[] | Caixa de entrada das DMs em ordem de atividade
`GET /v1/events` | Pública | — | 101 Upgrade | WebSocket pessoal: envie token no primeiro frame em 8 segundos
`POST /v1/dms/{id}/calls` | Bearer | kind | 201 Call | Ligar para amigo na DM individual
`GET /v1/calls` | Bearer | query: active | 200 Call[] | Histórico recente; active=1 filtra ligações em curso ou chamando
`GET /v1/calls/{call}` | Bearer | — | 200 Call | Consultar ligação
`POST /v1/calls/{call}/accept` | Bearer | — | 200 Call | Atender
`POST /v1/calls/{call}/decline` | Bearer | — | 200 Call | Recusar
`POST /v1/calls/{call}/end` | Bearer | — | 200 Call | Cancelar ou desligar
`POST /v1/calls/{call}/meeting` | Bearer | — | 200 {url, room, token, expires_at} | Obter token LiveKit para ligação aceita

### Seguidores e relacionamentos

Método e rota | Autorização | Corpo ou consulta | Sucesso | Função
---|---|---|---|---
`GET /v1/users/{user}/relationship` | Bearer | — | 200 {following, follows_you, friends} | Consultar vínculo sem alterar amizade
`PUT /v1/users/{user}/follow` | Bearer | — | 200 {following, follows_you, friends} | Seguir uma conta
`DELETE /v1/users/{user}/follow` | Bearer | — | 200 {following, follows_you, friends} | Deixar de seguir
`DELETE /v1/me/followers/{user}` | Bearer | — | 200 {following, follows_you, friends} | Remover um seguidor
`GET /v1/users/{user}/followers` | Bearer | query: offset | 200 User[] | Seguidores em páginas de 50
`GET /v1/users/{user}/following` | Bearer | query: offset | 200 User[] | Seguindo em páginas de 50
`GET /v1/badges/founder.png` | Pública | — | 200 binário | Selo PNG: Fundador
`GET /v1/badges/verified.png` | Pública | — | 200 binário | Selo PNG: Influência — 100 mil seguidores
