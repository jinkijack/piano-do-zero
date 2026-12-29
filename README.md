# Piano do zero

App Android para aprender piano, do "nunca toquei" ao avançado. Ele escuta o seu piano pelo microfone, mostra a próxima tecla e diz o que corrigir quando você erra.

![Quatro telas de prática: dica depois de um erro, duas mãos, cascata e partitura](docs/tocando.png)

## O que tem

- **Lições:** 19, em três níveis: achar as teclas, cinco dedos, acordes, duas mãos, leitura e escalas.
- **Músicas:** 16 clássicas, cada uma em versão simplificada e completa.
- **Três formas de ver a música:** passo a passo, cascata e partitura, sempre com o piano inteiro na tela.
- **Tempo:** de 25% a 150% da velocidade, repetição de trecho e metrônomo.
- **Entrada:** microfone, teclado com cabo USB ou toque na tela.
- **Suas músicas:** importação de MIDI (notas exatas) ou de gravação de piano solo (notas aproximadas).

![Lições, músicas, antes de tocar, resultado e progresso](docs/telas.png)

## Instalar

Baixe o APK em [Releases](../../releases) e abra no celular (Android 8 ou mais novo). O Android vai pedir para aceitar instalação de fonte desconhecida.

Os APKs de Releases usam sempre a mesma chave, então uma versão nova instala por cima da antiga e mantém o progresso. Um APK compilado por você usa outra chave: para trocar entre os dois é preciso desinstalar, e isso apaga o progresso.

## Estado do projeto

Primeira versão. Passa nos testes automáticos, mas **ainda não foi testada em um celular de verdade**: faltam conferir microfone, atraso do som, cabo USB e importação de gravações.

Resultados do detector de notas com gravações de um piano real, no computador:

| Situação | Acertos |
| --- | --- |
| Nota pedida pela lição | 153 de 153 |
| Acorde completo | 90 de 90 |
| Nota solta, sem saber qual esperar | 146 de 153 (falha nas mais agudas) |
| Melodia com uma nota a cada 0,35 s | 15 de 15 |
| Melodia com uma nota a cada 0,22 s | 9 de 15 |

Ele também pode confundir uma nota com a mesma uma oitava abaixo.

## Privacidade

O app não pede acesso à internet. O som do microfone é analisado no celular e descartado, sem gravação. As músicas importadas e o progresso ficam no aparelho, fora do backup do Android, e somem se o app for desinstalado.

## Compilar

Com o JDK 21 e o Android SDK 36, abra a pasta no Android Studio ou rode:

```bash
./gradlew :core:test :app:testDebugUnitTest
```

```bash
./gradlew :app:assembleRelease
```

O APK sai em `app/build/outputs/apk/release/`, assinado com a chave de teste do seu computador.

## Publicar uma versão

1. Mude `version` em `app/build.gradle.kts`, por exemplo para `1.1`.
2. Escreva o que mudou em `NOVIDADES.md`, sob um título com a mesma versão.
3. Envie para a `main`.

O GitHub Actions roda os testes, compila, assina e publica o APK em Releases. Se a versão já foi publicada, ele só roda os testes. Versões com hífen, como `1.1-beta`, saem marcadas como versão de teste.

A chave fica em dois segredos do repositório (Settings, Secrets and variables, Actions): `KEYSTORE_BASE64`, o arquivo da chave em Base64, e `KEYSTORE_PASSWORD`, a senha. O apelido da chave é `piano`. Sem eles, nada é publicado.

## Como está organizado

- `core/`: Kotlin puro, sem Android. Partituras, dedilhado, MIDI, detector de notas, transcrição, regras da prática, lições e músicas.
- `app/`: telas em Jetpack Compose, áudio, USB e armazenamento.

Para incluir uma música, coloque o MIDI em `app/src/main/assets/songs` e adicione uma linha em `core/.../Songs.kt`. As lições ficam em `core/.../Lessons.kt`.

## Expedition 33

O app reserva lugar para quatro faixas da trilha, de Lorien Testard, mas **não inclui as músicas**: nem áudio, nem notas. Quem tiver os arquivos adiciona no próprio celular. Este projeto não é oficial nem tem ligação com o jogo.

## Licenças

O código usa a [licença MIT](LICENSE). Ela não cobre os sons, as partituras, as fontes e os ícones de terceiros, que têm licenças próprias, listadas em [CREDITOS.md](CREDITOS.md).
