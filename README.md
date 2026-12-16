# TAKO

TAKO é um aplicativo Android nativo (Kotlin/Jetpack Compose) conectado a APIs independentes. O app roda no aparelho; o backend em Go expõe APIs HTTP e usa PostgreSQL como fonte dos dados persistentes.

## O que está implementado

- App Android nativo, tema escuro profundo e mascote TAKO.
- Cadastro e login nativos alinhados ao contrato documentado na branch `arena/59dc2469-tako` (`/v1/register`, `/v1/login`, `/v1/refresh`, `/v1/session`, `/v1/me`).
- Tela Comunidades consulta/cria comunidades por `/v1/communities`; Conversas lista `/v1/channels`, carrega mensagens e envia mensagens usando as rotas documentadas.
- Senhas armazenadas com bcrypt; refresh tokens armazenados como hash; access tokens assinados com HS256.
- Sessão do app armazenada cifrada com AES-GCM usando chave não exportável do Android Keystore.
- A tela Comunidades está limpa e sem os rascunhos/avisos anteriores.
- CI compila o APK e executa o fluxo de autenticação contra PostgreSQL.

**Limites desta etapa:** não há envio de e-mail para verificação ou redefinição de senha, limitação distribuída de tentativas, domínio/API pública nem política de produção configurada. O campo `email_verified` continua falso até existir um fluxo real de verificação. Voz, vídeo, mensagens, comunidades remotas, permissões e moderação ainda não estão implementados. Não usar o serviço local em produção.

## Rodar a API localmente

Requisitos: Docker com Compose. Na raiz do repositório:

```sh
cp .env.example .env
```

Edite `.env` e substitua **ambos** os valores de desenvolvimento. Depois:

```sh
docker compose up --build
```

O serviço `backend/` mantém a API PostgreSQL de autenticação anterior e **não implementa** as rotas `/v1/register`, `/v1/channels` e `/v1/communities` descritas na documentação da branch `arena/59dc2469-tako`. Para executar o app com cadastro/comunidades/conversas integrados, a URL configurada precisa apontar para uma instância daquela API completa. O serviço documentado deve ser executado/deployado separadamente; esta branch ainda não inclui essa API nem uma URL pública hospedada. O `GET /healthz` valida somente a API PostgreSQL atual.

O app aponta por padrão para `https://tako.lagoshost.com.br/`. Para trocar o ambiente, configure `TAKO_API_BASE_URL` com a origem da API, sem `/v1`. O WebSocket de cada canal usa `wss://tako.lagoshost.com.br/v1/channels/{id}/live`; o cliente envia o token no primeiro frame JSON conforme o contrato. As telas atualizam mensagens novas por eventos WebSocket e recarregam o histórico. Não configure senhas/chaves no Gradle ou no APK.

## Dados e segurança

PostgreSQL guarda contas e sessões. O e-mail e nome de usuário são normalizados para unicidade sem diferenciar maiúsculas/minúsculas; o username original é preservado para exibição. A API não retorna hash de senha. O logout revoga a sessão também no servidor; a validação de tokens protegidos consulta se a sessão segue ativa.

Configure `DATABASE_URL`, `JWT_SECRET` (aleatório, mínimo 32 bytes) e opcionalmente `PORT` no ambiente do servidor. Em produção use TLS na borda, segredo injetado por secret manager, backups protegidos, limites de requisição, monitoramento e política de retenção. Nunca reutilize `.env.example` em produção. Mídias grandes devem ir para armazenamento de objetos; o SQL guarda metadados e referências.

## Testes e build

O GitHub Actions executa `go test -race ./...` com PostgreSQL temporário e compila `:app:assembleDebug`. O APK debug fica como artefato temporário e usa a chave debug efêmera do runner; não o use para atualizações contínuas. Depois de configurar a chave abaixo, builds na branch `main` também geram `tako-release-apk`, assinado com a mesma chave permanente e com `versionCode` crescente. O release é o APK para instalações/atualizações normais.

### Configurar assinatura permanente (uma vez)

A chave privada nunca deve ser commitada nem enviada por chat. Em uma máquina confiável com JDK, gere um keystore PKCS#12 e guarde uma cópia offline segura:

```sh
keytool -genkeypair -v -keystore tako-release.p12 -storetype PKCS12 \
  -alias tako-release -keyalg RSA -keysize 3072 -validity 10000
base64 -w0 tako-release.p12
```

No GitHub, abra **Settings → Secrets and variables → Actions → New repository secret** e cadastre:

- `TAKO_RELEASE_KEYSTORE_B64`: saída base64 do comando acima (sem quebras de linha).
- `TAKO_RELEASE_STORE_PASSWORD`: senha do keystore.
- `TAKO_RELEASE_KEY_PASSWORD`: senha da chave, solicitada pelo `keytool` (pode ser a mesma).

Não coloque esses valores em arquivos do projeto, workflow, issues ou mensagens. Depois de mesclar à `main`, o Actions cria o artefato `tako-release-apk` com essa assinatura estável. **Na primeira troca do APK debug atual para o APK release será preciso desinstalar uma vez**, pois o debug foi assinado por uma chave temporária; isso apaga dados locais do app. Instale o release e, a partir daí, atualize sempre com os próximos `tako-release-apk` sem desinstalar. Se perder a chave, o Android não aceitará updates assinados com uma nova; mantenha o backup.

Este sandbox não possui JDK nem Android SDK, então a compilação Android é validada pelo runner do GitHub. A integração não consegue cadastrar secrets do repositório automaticamente: é necessário inserir os três secrets uma vez nas configurações acima.

## Arquitetura e próximos passos

- Android: Kotlin, Compose, MVVM, Ktor Client e tokens cifrados pelo Android Keystore.
- API: Go, `net/http`, PostgreSQL via pgx, migrations SQL versionadas.
- Próximo: verificação e recuperação de e-mail, limitação de tentativas, testes instrumentados do fluxo Android e deployment HTTPS; depois comunidades remotas, mensagens persistentes e eventos WebSocket.
- Redis será considerado para presença/fan-out temporários; não substitui PostgreSQL. WebRTC/TURN e push serão adicionados quando houver infraestrutura e cenários de operação definidos.
