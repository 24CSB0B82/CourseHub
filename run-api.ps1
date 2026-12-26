# Compiles and runs the CourseHub Java 17 REST API without Maven.
$ErrorActionPreference = "Stop"

$jdk17 = "C:\Program Files\Eclipse Adoptium\jdk-17.0.21.10002-hotspot"
$javac = if (Test-Path "$jdk17\bin\javac.exe") { "$jdk17\bin\javac.exe" } else { "javac" }
$java  = if (Test-Path "$jdk17\bin\java.exe")  { "$jdk17\bin\java.exe" }  else { "java" }

New-Item -ItemType Directory -Force -Path "lib", "out\main" | Out-Null

$deps = @{
    "lib\postgresql-42.7.5.jar" = "https://repo1.maven.org/maven2/org/postgresql/postgresql/42.7.5/postgresql-42.7.5.jar"
    "lib\gson-2.11.0.jar"       = "https://repo1.maven.org/maven2/com/google/code/gson/gson/2.11.0/gson-2.11.0.jar"
}

foreach ($entry in $deps.GetEnumerator()) {
    if (-not (Test-Path $entry.Key)) {
        Write-Host "Downloading $($entry.Key)..."
        Invoke-WebRequest -Uri $entry.Value -OutFile $entry.Key
    }
}

$sources = Get-ChildItem -Path "src\main\java" -Filter "*.java" -Recurse | Select-Object -ExpandProperty FullName
Write-Host "Compiling $($sources.Count) Java source files..."
& $javac -encoding UTF-8 -d "out\main" -cp "lib\*" $sources
if ($LASTEXITCODE -ne 0) { exit $LASTEXITCODE }

Write-Host "Starting CourseHub REST API..."
& $java -cp "out\main;lib\*" com.coursehub.ApiServer
