# StreamHub

Player de listas IPTV com visual de catálogo (Android, Android TV e TV Box). Sem cadastro e sem pagamento:
o usuário abre, adiciona a própria lista e assiste. O app **não traz canais nem conteúdo**.

## Listas aceitas
- **Xtream Codes**: servidor, usuário e senha (separa TV ao vivo, filmes e séries).
- **M3U/M3U8**: por link ou arquivo do aparelho.
- Várias listas salvas; trocar, renomear, remover e atualizar em Configurações.

## Recursos
- Início com destaque, Continuar assistindo, Em alta/Recentes, Canais, Filmes e Séries; filas por categoria.
- Detalhes com sinopse, temporadas e episódios (Xtream) e guia de programação curto dos canais (Xtream).
- Busca, favoritos, histórico (continua de onde parou) e controle dos pais com PIN (esconde categorias adultas).
- Player com barra de progresso, legenda, troca de áudio, qualidade e proporção da imagem.
- Atualiza a lista sozinho ao abrir (mostra a salva na hora e atualiza em segundo plano).

## Como gerar o APK (GitHub)
1. Crie um repositório e envie **todo o conteúdo** desta pasta (inclusive `.github`).
2. Aba **Actions > Gerar APK > Run workflow** (ou rode a cada envio).
3. Baixe `launcher-apk` em Artifacts (uns 3 a 6 minutos). Para link direto, crie uma tag `v1.0`: o APK vai para Releases.

## Instalar
- **Android TV / TV Box**: app Downloader com o link do APK, ou `adb install app-release.apk`.
- **Celular**: abra o APK e permita instalar de fonte desconhecida.

## Importante
- A senha da chave de assinatura (`streamhub.jks`) está no `app/build.gradle.kts`. Deixe o repositório **privado**.
- P2P Binstream: não está incluído (veja a conversa com o desenvolvedor).
