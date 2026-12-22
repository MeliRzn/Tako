# Referência HTTP do Tako

Gerada por `python3 tools/contract.py`. `?` indica campo opcional. Corpos JSON, salvo os arquivos. Nomes entre chaves são parâmetros do caminho. Veja os modelos completos em [openapi.json](openapi.json) e os fluxos em [INTEGRACAO.md](INTEGRACAO.md).

## Páginas da conta

Método e rota | Autorização | Corpo ou consulta | Sucesso | Função
---|---|---|---|---
`GET /esqueci-senha` | Pública | — | 200 string | Solicitar código de recuperação por e-mail
`GET /confirmar-email` | Pública | — | 200 string | Página HTML de confirmação de e-mail
`GET /redefinir-senha` | Pública | — | 200 string | Página HTML de redefinição de senha

## Conta e sessão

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

## Pessoas e conversas privadas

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

## Comunidades e moderação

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

## Canais e atividades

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

## Chat e mídia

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

## Integrações e administração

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

## Diretório e gestão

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

## Conversas e ligações no aplicativo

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

## Seguidores e relacionamentos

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
