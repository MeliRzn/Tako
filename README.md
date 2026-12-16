# TAKO

TAKO é um aplicativo Android nativo (Kotlin/Jetpack Compose) conectado a APIs independentes. O app roda no aparelho; o backend em Go expõe APIs HTTP e usa PostgreSQL como fonte dos dados persistentes.

## O que está implementado

- App Android nativo, tema escuro profundo e mascote TAKO.
- Cadastro com e-mail, nome de usuário e senha; login por e-mail ou nome de usuário.
- API Go com PostgreSQL: criação de conta, login, `GET /v1/me`, logout, access tokens de 15 minutos e refresh tokens rotativos de 30 dias.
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

A API escuta em `http://localhost:8080`; `GET /healthz` verifica a conexão com o PostgreSQL. O contêiner aplica a migration inicial ao iniciar. Os valores do `.env.example` são somente exemplos locais e não devem ser usados em implantação.

Para conectar o emulador Android, o build de debug usa `http://10.0.2.2:8080/`. Em um aparelho físico, informe o endereço LAN da máquina com `-PTAKO_API_BASE_URL=http://IP_DA_MAQUINA:8080/` e permita o acesso na rede local. **HTTP e tráfego sem TLS são apenas para desenvolvimento.** Release exige `-PTAKO_API_BASE_URL=https://seu-dominio` e uma API atrás de HTTPS. Não configure senhas/chaves no Gradle ou no APK.

## Dados e segurança

PostgreSQL guarda contas e sessões. O e-mail e nome de usuário são normalizados para unicidade sem diferenciar maiúsculas/minúsculas; o username original é preservado para exibição. A API não retorna hash de senha. O logout revoga a sessão também no servidor; a validação de tokens protegidos consulta se a sessão segue ativa.

Configure `DATABASE_URL`, `JWT_SECRET` (aleatório, mínimo 32 bytes) e opcionalmente `PORT` no ambiente do servidor. Em produção use TLS na borda, segredo injetado por secret manager, backups protegidos, limites de requisição, monitoramento e política de retenção. Nunca reutilize `.env.example` em produção. Mídias grandes devem ir para armazenamento de objetos; o SQL guarda metadados e referências.

## Testes e build

O GitHub Actions executa `go test -race ./...` com um PostgreSQL temporário e compila `:app:assembleDebug`. O APK de depuração é disponibilizado como artefato por 14 dias quando os dois jobs passam. Este sandbox não possui JDK nem Android SDK, portanto a compilação Android é validada pelo runner do GitHub.

## Arquitetura e próximos passos

- Android: Kotlin, Compose, MVVM, Ktor Client e tokens cifrados pelo Android Keystore.
- API: Go, `net/http`, PostgreSQL via pgx, migrations SQL versionadas.
- Próximo: verificação e recuperação de e-mail, limitação de tentativas, testes instrumentados do fluxo Android e deployment HTTPS; depois comunidades remotas, mensagens persistentes e eventos WebSocket.
- Redis será considerado para presença/fan-out temporários; não substitui PostgreSQL. WebRTC/TURN e push serão adicionados quando houver infraestrutura e cenários de operação definidos.
