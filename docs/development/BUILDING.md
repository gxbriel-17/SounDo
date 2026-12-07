# Building SounDo on Windows and macOS/Linux

Use the repository's Gradle wrapper and a local **JDK 17**. The project does not pin a JDK installation path: do not add `org.gradle.java.home` with a machine-specific path to the checked-in `gradle.properties`.

The native ByeDPI source is a Git submodule. After a normal clone, initialize the required source with `git submodule update --init -- app/src/main/cpp/byedpi` before building.

## Android Studio

Open **Settings → Build, Execution, Deployment → Build Tools → Gradle** and set **Gradle JDK** to a JDK 17 installation. This setting is local to the IDE. Android SDK, platform 36, Build Tools 35.0.0, NDK, and CMake must also be installed as required by the project build files.

## Command line

Set `JAVA_HOME` to the local JDK 17 directory for the current terminal, then put its `bin` directory on `PATH`.

PowerShell:

```powershell
$env:JAVA_HOME = "<path-to-jdk-17>"
$env:Path = "$env:JAVA_HOME\bin;$env:Path"
java -version
.\gradlew.bat testDebugUnitTest assembleDebug
```

macOS/Linux:

```sh
export JAVA_HOME="<path-to-jdk-17>"
export PATH="$JAVA_HOME/bin:$PATH"
java -version
./gradlew testDebugUnitTest assembleDebug
```

Confirm `java -version` reports 17. `local.properties` and Gradle user-level settings may contain local SDK/JDK paths; keep them out of Git. Release builds additionally require the owner's local signing credentials.
