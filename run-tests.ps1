# Compiles and runs JUnit 5 concurrency & transaction tests without Maven.
$ErrorActionPreference = "Stop"

$jdk17 = "C:\Program Files\Eclipse Adoptium\jdk-17.0.21.10002-hotspot"
$javac = if (Test-Path "$jdk17\bin\javac.exe") { "$jdk17\bin\javac.exe" } else { "javac" }
$java  = if (Test-Path "$jdk17\bin\java.exe")  { "$jdk17\bin\java.exe" }  else { "java" }

New-Item -ItemType Directory -Force -Path "lib", "out\main", "out\test" | Out-Null

$deps = @{
    "lib\postgresql-42.7.5.jar"                        = "https://repo1.maven.org/maven2/org/postgresql/postgresql/42.7.5/postgresql-42.7.5.jar"
    "lib\gson-2.11.0.jar"                              = "https://repo1.maven.org/maven2/com/google/code/gson/gson/2.11.0/gson-2.11.0.jar"
    "lib\junit-platform-console-standalone-1.11.4.jar" = "https://repo1.maven.org/maven2/org/junit/platform/junit-platform-console-standalone/1.11.4/junit-platform-console-standalone-1.11.4.jar"
}

foreach ($entry in $deps.GetEnumerator()) {
    if (-not (Test-Path $entry.Key)) {
        Write-Host "Downloading $($entry.Key)..."
        Invoke-WebRequest -Uri $entry.Value -OutFile $entry.Key
    }
}

$mainSources = Get-ChildItem -Path "src\main\java" -Filter "*.java" -Recurse | Select-Object -ExpandProperty FullName
$testSources = Get-ChildItem -Path "src\test\java" -Filter "*.java" -Recurse | Select-Object -ExpandProperty FullName

& $javac -encoding UTF-8 -d "out\main" -cp "lib\*" $mainSources
if ($LASTEXITCODE -ne 0) { exit $LASTEXITCODE }

& $javac -encoding UTF-8 -d "out\test" -cp "out\main;lib\*" $testSources
if ($LASTEXITCODE -ne 0) { exit $LASTEXITCODE }

& $java -jar "lib\junit-platform-console-standalone-1.11.4.jar" execute `
    --class-path "out\main;out\test;lib\postgresql-42.7.5.jar;lib\gson-2.11.0.jar" `
    --select-class "com.coursehub.RegistrationConcurrencyIT"
exit $LASTEXITCODE
