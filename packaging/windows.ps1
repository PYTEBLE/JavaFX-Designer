# Baut aus "mvn package" einen Programmordner mit eigener Java-Laufzeit in dist/.
# Braucht ein JDK 21 (jpackage) im PATH. Auf dem Zielrechner muss kein Java installiert sein.
$ErrorActionPreference = "Stop"
$root = Split-Path $PSScriptRoot
$in = "$root/target/app"
Remove-Item $in, "$root/dist" -Recurse -Force -ErrorAction SilentlyContinue
New-Item $in -ItemType Directory | Out-Null
Copy-Item "$root/target/javafx-designer.jar" $in

jpackage --type app-image --name "JavaFX Designer" --app-version 0.1.0 `
  --input $in --main-jar javafx-designer.jar --main-class designer.Launcher `
  --module-path "$root/target/libs" `
  --add-modules "javafx.controls,javafx.fxml,java.prefs,java.compiler,java.logging,java.xml,jdk.unsupported" `
  --icon "$root/packaging/icon.ico" --dest "$root/dist"
if ($LASTEXITCODE) { throw "jpackage ist mit $LASTEXITCODE gescheitert" }
