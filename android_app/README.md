# Infinity Player — Android Native

Projeto Android nativo em **Kotlin + ExoPlayer (Media3)**, migrado do app Kivy/Python.

## Estrutura

```
android_app/
├── app/
│   ├── src/main/
│   │   ├── java/com/infinityplayer/
│   │   │   ├── InfinityApp.kt               # Application singleton (managers)
│   │   │   ├── data/
│   │   │   │   ├── model/Models.kt           # Channel, VodItem, Profile, FavoriteEntry...
│   │   │   │   ├── repository/
│   │   │   │   │   ├── M3UParser.kt          # Parser M3U/M3U8
│   │   │   │   │   ├── XtreamRepository.kt   # API Xtream Codes
│   │   │   │   │   └── StalkerRepository.kt  # Stalker Middleware / MAC
│   │   │   │   └── local/
│   │   │   │       ├── FavoritesManager.kt   # favorites.json
│   │   │   │       ├── HistoryManager.kt     # history.json
│   │   │   │       ├── ProfileManager.kt     # profiles.json
│   │   │   │       └── SettingsManager.kt    # SharedPreferences
│   │   │   ├── ui/
│   │   │   │   ├── login/LoginActivity.kt    # Login + tabs M3U/Xtream/Stalker
│   │   │   │   ├── main/
│   │   │   │   │   ├── MainActivity.kt       # ViewPager2 + TabLayout
│   │   │   │   │   ├── ChannelsFragment.kt   # Grid canais ao vivo + sidebar categorias
│   │   │   │   │   ├── MoviesFragment.kt     # Grid filmes
│   │   │   │   │   ├── SeriesFragment.kt     # Grid séries
│   │   │   │   │   ├── FavoritesFragment.kt  # Favoritos
│   │   │   │   │   └── HistoryFragment.kt    # Histórico
│   │   │   │   ├── player/PlayerActivity.kt  # ExoPlayer, controles, PiP, favorito
│   │   │   │   ├── detail/DetailActivity.kt  # Detalhes filme/série
│   │   │   │   └── settings/SettingsActivity.kt
│   │   │   └── service/PlaybackService.kt    # Media3 background service
│   │   ├── res/
│   │   │   ├── layout/                       # XMLs de todas as telas
│   │   │   ├── values/colors.xml             # Paleta idêntica ao Kivy
│   │   │   ├── values/themes.xml             # Tema escuro Material3
│   │   │   └── drawable/                     # Formas dos cards, badges, gradientes
│   │   └── AndroidManifest.xml
│   ├── build.gradle
│   └── proguard-rules.pro
├── gradle/libs.versions.toml
├── build.gradle
└── settings.gradle
```

## Paleta de cores (idêntica ao app Kivy)

| Kivy (RGBA) | Hex | Uso |
|---|---|---|
| 0.06, 0.12, 0.22 | `#0F1F38` | Fundo da tela de Login |
| 0.07, 0.07, 0.10 | `#12121A` | Fundo principal |
| 0.09, 0.09, 0.13 | `#17171F` | Header / AppBar |
| 0.12, 0.13, 0.16 | `#1E2129` | Cards |
| 0.95, 0.65, 0.18 | `#F2A62E` | Accent (foco, seleção, tabs) |
| 0.91, 0.12, 0.21 | `#E81F35` | Labels de seção |
| 0.40, 0.65, 1.00 | `#66A6FF` | Texto EPG/info |

## Como abrir no Android Studio

1. `File → Open` → selecione a pasta `android_app/`
2. Aguarde o Gradle sync
3. `Run → Run 'app'` ou gere APK/AAB em `Build → Generate Signed Bundle`

## Dependências principais

- `media3-exoplayer` 1.4.0 — reprodução HLS, MPEG-TS, RTSP
- `glide` 4.16.0 — logos de canais e posters
- `okhttp3` 4.12.0 — requisições HTTP (Xtream, Stalker, M3U)
- `gson` 2.11.0 — serialização JSON dos managers
- `material` 1.12.0 — componentes Material 3 com tema escuro

## Features implementadas

- [x] Login com 3 protocolos: M3U, Xtream Codes, Stalker/MAC
- [x] Perfis múltiplos com persistência JSON
- [x] Grid de canais ao vivo com sidebar de categorias
- [x] Grid de filmes e séries (Xtream)
- [x] PlayerActivity com ExoPlayer — sem crashe de ANR
- [x] Auto-retry em live streams após erro
- [x] Controles com auto-hide (4s)
- [x] Navegação entre canais (anterior/próximo) no player
- [x] Favoritos com toggle (★)
- [x] Histórico de reprodução
- [x] Picture-in-Picture (Android 8+)
- [x] Badges de resolução (HD/FHD/4K) e codec
- [x] Configurações: auto-resume, controle parental, limpar cache
- [x] Serviço de reprodução em background (Media3 Session)
- [x] Fullscreen imersivo no player
- [x] Tela de detalhes de filme: poster, sinopse, elenco, diretor, rating
- [x] ProGuard para release otimizado
- [x] network_security_config (cleartext permitido para HTTP streams)
