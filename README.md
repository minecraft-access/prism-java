# prism-java

Zero-dependency Java 25 (FFM) bindings for [PRISM](https://github.com/ethindp/prism) (*Platform-agnostic Reader Interface for Speech and Messages*), providing access to system screen readers, Braille displays, and speech synthesis engines.

## Disclaimer

These bindings are an AI generated proof of concept and are not currently intended for usage by general developers.
Migrating to PRISM is an ongoing project for the Minecraft Access mods,
 and this POC is an important step in ensuring that the Minecraft Access codebase is ready for human-reviewed bindings instead of purely AI coded ones.

## Requirements

- **Java 25** or newer
- Native access enabled for the `org.mcaccess.prism` JPMS module (or `ALL-UNNAMED` when on the classpath):
  ```
  --enable-native-access=org.mcaccess.prism
  ```
- Bundled native binaries are included for:
  - Windows (`amd64`, `aarch64`)
  - Linux (`amd64`, `aarch64`)
  - macOS (universal `amd64` + `arm64`)

## Maven Dependency

```xml
<dependency>
    <groupId>org.mcaccess</groupId>
    <artifactId>prism</artifactId>
    <version>0.18.4</version>
</dependency>
```

## Quick Start

### Speaking Text with the Best Available Backend

```java
import org.mcaccess.prism.Backend;
import org.mcaccess.prism.Context;

try (Context ctx = new Context();
     Backend backend = ctx.createBest()) {
    backend.output("Hello from PRISM!", true);
}
```

### Synthesizing Speech to Memory

```java
import org.mcaccess.prism.AudioData;
import org.mcaccess.prism.Backend;
import org.mcaccess.prism.Context;

try (Context ctx = new Context();
     Backend backend = ctx.createBest()) {
    if (backend.getFeatures().supportsSpeakToMemory()) {
        AudioData audio = backend.speakToMemory("Synthesized PCM audio");
        System.out.printf("Frames: %d (%d ch @ %d Hz)%n",
                audio.frameCount(), audio.channels(), audio.sampleRate());
    }
}
```

### Registering a Custom Java Backend

```java
import org.mcaccess.prism.Backend;
import org.mcaccess.prism.BackendFeatures;
import org.mcaccess.prism.BackendId;
import org.mcaccess.prism.Context;
import org.mcaccess.prism.CustomBackend;
import org.mcaccess.prism.Registry;
import org.mcaccess.prism.RegistryBuilder;

public final class PrintBackend implements CustomBackend {
    @Override
    public void speak(String text, boolean interrupt) {
        System.out.println(text);
    }
}

BackendId id;
Registry registry;
try (RegistryBuilder builder = new RegistryBuilder()) {
    id = builder.addBackend(
            "Printer",
            10,
            PrintBackend.class,
            BackendFeatures.of(BackendFeatures.BIT_REQUIRES_EXPLICIT_SELECTION)
    );
    registry = builder.freeze();
}

try (registry;
     Context ctx = new Context(registry);
     Backend backend = ctx.create(id)) {
    backend.speak("Hello from a custom Java backend!");
}
```

### Diagnostic Logging

```java
import org.mcaccess.prism.LogLevel;
import org.mcaccess.prism.Prism;

Prism.installSystemLogger();
Prism.setLogLevel(LogLevel.INFO);
```

## Native Library Overrides

By default, `prism-java` extracts the bundled PRISM binary into a user-private, SHA-256-verified cache directory (`LOCALAPPDATA`, `~/Library/Caches`, or `XDG_CACHE_HOME`/`~/.cache`). You can override resolution via:

- `Prism.load(Path)` — explicitly load a PRISM library file or directory before first use.
- `-Dprism.library.path=/path/to/libprism.so` — load from an explicit file or directory.
- `-Dprism.library.extract=false` — disable bundled extraction and load from `java.library.path` via `System.loadLibrary("prism")`.

## Building and Testing

```bash
mvn verify
```

To publish signed release artifacts, activate the `release` profile (`mvn deploy -Prelease`).

## License

`prism-java` is licensed under the [Mozilla Public License, Version 2.0](LICENSE). Third-party notices and license texts for the bundled PRISM native libraries are included in `META-INF/NOTICE` and `META-INF/LICENSES/` inside the distributed JAR.
