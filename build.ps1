<#
  构建聚合音乐 API。

  产物：AllMusicAggregateApi.jar，同时复制到 BungeeCord 的 plugins/AllMusic/api 目录
  （可加 -NoDeploy 跳过）。
#>
param(
    [string]$JavaHome = "D:/Library/DevelopmentKit/Java/Zulu/zulu8",
    [string]$AllMusicJar = "D:/Game/Minecraft/Server/BC/plugins/[bungeecord]AllMusic_Server-4.2.9.jar",
    [string]$DeployTo = "D:/Game/Minecraft/Server/BC/plugins/AllMusic/api",
    [switch]$NoDeploy
)

$ErrorActionPreference = "Stop"
$root = Split-Path -Parent $MyInvocation.MyCommand.Path
Set-Location $root

$javac = Join-Path $JavaHome "bin/javac.exe"
$jar = Join-Path $JavaHome "bin/jar.exe"
if (-not (Test-Path $javac)) { throw "找不到 javac：$javac" }
if (-not (Test-Path $AllMusicJar)) { throw "找不到 AllMusic 插件 jar：$AllMusicJar" }

if (Test-Path build) { Remove-Item -Recurse -Force build }
New-Item -ItemType Directory -Path build/classes | Out-Null

$sources = Get-ChildItem -Recurse -Filter *.java src/main/java | ForEach-Object { $_.FullName }
& $javac -source 8 -target 8 -encoding UTF-8 -Xlint:-options -cp $AllMusicJar -d build/classes $sources
if ($LASTEXITCODE -ne 0) { throw "编译失败" }

# jar 根必须存在单字节内容为 '2' 的 version 条目，否则 AllMusic 判定为旧版 API 并跳过加载。
$versionFile = Join-Path $root "build/version"
[IO.File]::WriteAllBytes($versionFile, [byte[]](0x32))

& $jar cf AllMusicAggregateApi.jar -C build/classes . -C build version
if ($LASTEXITCODE -ne 0) { throw "打包失败" }

Write-Host ("构建完成：" + (Join-Path $root "AllMusicAggregateApi.jar"))

if (-not $NoDeploy -and (Test-Path $DeployTo)) {
    Copy-Item AllMusicAggregateApi.jar (Join-Path $DeployTo "AllMusicAggregateApi.jar") -Force
    Write-Host ("已复制到：" + $DeployTo)
}
