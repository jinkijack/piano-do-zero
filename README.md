# Piano do zero

App Android que escuta o piano pelo microfone (ou cabo USB) e ensina a tocar, do zero ao avançado.

- `core/`: regras em Kotlin puro (partituras, dedilhado, MIDI, detector de notas, lições, músicas).
- `app/`: telas em Compose, áudio e armazenamento.

Abra a pasta no Android Studio ou use o Gradle 8.14 com o JDK 21:

    gradle :core:test :app:testDebugUnitTest
    gradle :app:assembleRelease

O APK sai em `app/build/outputs/apk/release/`. Ele usa a chave de teste; para a Play Store, troque o `signingConfig` em `app/build.gradle.kts` por uma chave sua.

Os créditos das partituras, dos sons e das fontes estão no app, em Ajustes, Créditos.
