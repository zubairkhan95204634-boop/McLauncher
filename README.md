# MCLauncher

Minecraft Java Edition launcher. Pehle Android (phone), baad me PC.

## Structure

```
MCLauncher/
├── core/      Pure Java. Phone aur PC dono me same code chalega.
│   ├── GameInstaller          version manifest, client jar, libraries, assets download (SHA1 verify, 8 parallel)
│   ├── Rules                  Mojang OS/feature rules + argument resolution
│   ├── LaunchCommandBuilder   java command list (classpath, jvm args, game args)
│   ├── NativesExtractor       purane versions ke native jars extract
│   ├── Account                offline account (Microsoft login baad me)
│   └── Main                   PC CLI: list | install | cmd
└── android/   Phone app (ek screen: version chuno, Install, Play)
    ├── MainActivity
    ├── GameRuntime            interface: game ko asli me start karne wala hissa
    └── StubGameRuntime        placeholder (abhi game start nahi karta)
```

## Kya ho chuka hai

- `core` compile hota hai (Java 11 level) aur offline self test me 18/18 checks pass.
- Android app ka code likha hai, lekin **abhi compile nahi kiya gaya** (is sandbox me Android SDK nahi hai).
- Mojang servers sandbox se blocked the, isliye **real download abhi test nahi hua**.

## Run / test

Core self test (network nahi chahiye):

```
./gradlew :core:selfTest
```

PC par CLI se check (internet chahiye):

```
./gradlew :core:run --args="list"      # agar application plugin add karo
# ya core compile karke: java -cp core/build/classes/java/main:gson.jar com.mclauncher.core.Main list
```

Android: project ko Android Studio me kholo, phone connect karke `android` module run karo.
Game files app ki external files folder me `.minecraft` ke andar jaati hain.

## Abhi baaki hai (zaroori)

1. **Game runtime integration** — sabse bada kaam. Phone par Minecraft Java chalane ke liye ARM Java runtime (JRE),
   LWJGL3 Android port aur OpenGL translation layer chahiye (jaise PojavLauncher me hai).
   `GameRuntime` interface isi ke liye bana hai; `StubGameRuntime` ki jagah asli implementation lagani hai.
   Har component ka **license pehle check karo** (PojavLauncher/uske components ki shartein follow karni hongi).
2. Microsoft account login (abhi sirf offline mode).
3. Modded versions (`inheritsFrom` merge — Fabric/Forge).
4. Java version selection (`javaVersion` field ke hisaab se 8/17/21 JRE).
5. PC module (`core` reuse hoga).
