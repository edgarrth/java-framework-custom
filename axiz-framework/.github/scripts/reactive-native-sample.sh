#!/usr/bin/env bash
# Un servicio reactivo real generado verifica los contratos, BlockHound, AOT y la imagen nativa.
set -euo pipefail
cd "$(dirname "$0")/../.."
./mvnw --bootstrap
revision=$(cat version.txt)
./mvnw -B -ntp install -DskipTests
mkdir -p "$PWD/target/reactive-native-acceptance"
acceptance_root=$(mktemp -d "$PWD/target/reactive-native-acceptance/run.XXXXXX")
fixture="$acceptance_root/sample-native-orders"
./mvnw -B -ntp -q -pl codegen/axiz-codegen \
  org.codehaus.mojo:exec-maven-plugin:3.5.1:exec \
  -Dexec.executable=java \
  -Dexec.classpathScope=runtime \
  "-Dexec.args=--add-exports jdk.compiler/com.sun.tools.javac.api=ALL-UNNAMED --add-exports jdk.compiler/com.sun.tools.javac.file=ALL-UNNAMED --add-exports jdk.compiler/com.sun.tools.javac.parser=ALL-UNNAMED --add-exports jdk.compiler/com.sun.tools.javac.tree=ALL-UNNAMED --add-exports jdk.compiler/com.sun.tools.javac.util=ALL-UNNAMED --class-path %classpath \"$PWD/.github/scripts/GenerateReactiveNativeSample.java\" \"$fixture\" \"$PWD/codegen/axiz-codegen/src/test/resources/contracts/orders.yaml\" \"$PWD/codegen/axiz-codegen/src/test/resources/events.yaml\" $revision"
# BlockHound y las pruebas de bytecode corren en la JVM. La aceptación arranca el ELF con PostgreSQL y SQS.
cd "$fixture"
./mvnw -B -ntp spotless:check verify -Daxiz.it.requireDocker=true
AXIZ_CONFIG_ENVIRONMENT=ci ./mvnw -B -ntp -Pnative package native:compile-no-fork
if ! python3 "$OLDPWD/.github/scripts/check-native-reactive-sample.py" --module "$fixture"; then
  for log in target/native-runtime-*.log; do [[ ! -f "$log" ]] || tail -80 "$log"; done
  exit 1
fi
