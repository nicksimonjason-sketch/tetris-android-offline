# 🧱 Tetris Neon — Tetris clássico offline para Android

Jogo de Tetris clássico, nativo Android (Java puro, **zero dependências**),
**100% offline** — o app não pede nenhuma permissão, nem internet.
Visual neon sobre azul-noite, pensado para jogar com uma mão no celular.

## 📲 Instalar e jogar (sem compilar nada)

1. Baixe o **`tetris-neon.apk`** da [Release v1.0.0](../../releases/tag/v1.0.0)
   direto no celular Android.
2. Abra o arquivo baixado. Se o Android perguntar, permita
   **"Instalar apps desconhecidos"** para o navegador/gerenciador de arquivos.
3. Toque em **Instalar**, abra o **Tetris Neon** e jogue. 🎮

> Requer Android 8.0 (API 26) ou mais novo. O APK é assinado com a chave de
> debug gerada pelo build automático — perfeito para uso pessoal.

Toda vez que algo é enviado para a branch `main`, o GitHub Actions
([workflow `build-apk.yml`](.github/workflows/build-apk.yml)) recompila o APK
e atualiza a Release automaticamente.

## 🎮 Como jogar

| Ação | Botões | Gestos no tabuleiro |
|---|---|---|
| Mover | ◀ ▶ (segure para repetir) | arrastar para os lados |
| Descer rápido | ▼ (segure) | arrastar para baixo |
| Girar | ⟳ | toque rápido |
| Soltar de uma vez (hard drop) | ⤓ | deslize rápido para baixo |
| Guardar peça (hold) | ⇄ GUARDAR | deslize para cima |
| Pausar / continuar | ❚❚ ou ícone no topo | — |
| Novo jogo | ↺ NOVO JOGO | — |

Regras clássicas: tabuleiro 10×20, as 7 peças com sorteio em "bolsa de 7"
(7-bag), rotação com wall kicks, peça fantasma (ghost), próxima peça,
peça guardada (hold, 1× por peça), trava com delay de 0,5 s, níveis a cada
10 linhas (a velocidade aumenta), pontuação 100/300/500/800 × nível,
bônus por descida suave (+1/célula) e hard drop (+2/célula) e recorde
salvo no aparelho. Sons leves e vibração podem ser desligados no ícone ♪.

## 🎨 Paleta de cores

Fundo em degradê azul-noite (`#0B1026` → `#1D1145`), painéis `#141B3D`
com borda `#33407A`, texto `#E8ECFF` e peças neon:

| Peça | Cor | Hex |
|---|---|---|
| I | ciano | `#22D3EE` |
| O | amarelo | `#FACC15` |
| T | roxo | `#A855F7` |
| S | verde | `#4ADE80` |
| Z | rosa | `#FB7185` |
| J | azul | `#60A5FA` |
| L | laranja | `#FB923C` |

Acentos do título e dos botões: ciano `#22D3EE` → rosa `#FF4D8D`.

## 🛠️ Compilar você mesmo

Pré-requisitos: JDK 17, Gradle 8.7+ e Android SDK (platform 34).

```bash
gradle assembleDebug
# APK gerado em app/build/outputs/apk/debug/app-debug.apk
```

Ou abra a pasta no Android Studio e rode no aparelho/emulador.
O código inteiro do jogo fica em um único arquivo:
`app/src/main/java/br/com/salomao/tetrisneon/MainActivity.java`
(tabuleiro, regras, desenho em Canvas e controles).

## 📄 Licença

MIT — veja [LICENSE](LICENSE). Projeto pessoal, sem afiliação com a
The Tetris Company.
