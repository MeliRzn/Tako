# TAKO

Plataforma nativa Android para comunicação e comunidades. O repositório foi iniciado sem código de aplicação; esta primeira etapa estabelece a fundação Android nativa em Kotlin/Jetpack Compose e documenta uma arquitetura incremental. Não há backend configurado ainda, portanto a fundação não simula autenticação, mensagens remotas, chamadas ou persistência sincronizada.

## Estado atual

**Fundação Android:** módulo nativo em Kotlin/Compose, tema escuro profundo, navegação inicial e persistência Room. A tela Comunidades permite criar e excluir rascunhos locais, identificados explicitamente como não publicados e não compartilhados. Ainda não há autenticação real, backend, servidores remotos, mensagens, transporte em tempo real nem chamadas. Nenhuma credencial ou segredo deve ser incluído no código.

## Requisitos de desenvolvimento

- Android Studio com JDK 17 e SDK Android (compileSdk 35).
- Gradle 8.9 / Android Gradle Plugin 8.7.3.
- `:app` usa Kotlin 2.0.21 e Jetpack Compose.
- `minSdk 23` (Android 6.0), para ampliar cobertura inicial. APIs posteriores devem ser protegidas por verificações de versão; recursos que não existam no API 23 devem ter alternativa ou indisponibilidade explícita.

Abra o diretório raiz no Android Studio e aguarde a sincronização do Gradle. Este sandbox não possui Java/Android SDK e não consegue baixar o SDK diretamente dos repositórios oficiais, então a compilação ocorre no GitHub Actions (`.github/workflows/android-build.yml`), usando o Android SDK já instalado na imagem oficial do runner. O workflow compila o APK de depuração e publica o artefato `tako-debug-apk` por 14 dias após o job terminar com sucesso.

## Arquitetura planejada

Separação incremental em camadas, sem acoplar UI a infraestrutura:

- `app`: Activity, navegação e composição da aplicação.
- `core`: design system, modelos compartilhados e abstrações de plataforma.
- `feature/*`: funcionalidades isoladas (conta, comunidades, mensagens, perfil).
- `data`: repositórios e fontes locais/remotas quando backend for definido.
- Backend independente: API autenticada, PostgreSQL, eventos/WebSocket e armazenamento de objetos; Redis, push e WebRTC/TURN somente quando os requisitos e operações reais forem definidos.

A autorização deve ser aplicada no backend. A UI não deve afirmar entrega de mensagem sem confirmação do serviço. Para funcionalidades de mídia e notificações, solicitar permissões apenas no contexto de uso e seguir os ciclos de vida nativos.

## Roteiro

1. Fundação Android, design system, navegação e decisões de arquitetura.
2. Backend seguro e fluxo de conta/sessão; persistência local e sincronização.
3. Amigos, conversas, comunidades, canais de texto, arquivos e push.
4. Cargos, permissões, moderação, convites e busca.
5. Voz, vídeo, chamadas, canais de voz e MediaProjection/WebRTC com TURN.
6. Testes unitários, integração e instrumentados; acessibilidade, desempenho e segurança.
7. Build de debug/release, assinatura fora do repositório, instalação e distribuição.

Cada etapa depende de contratos de produto/backend e deve ser testada antes de ser considerada concluída. Não há neste momento serviço de backend ou ambiente de produção configurado.
