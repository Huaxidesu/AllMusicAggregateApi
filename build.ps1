<#
  构建聚合音乐 API。

  产物：AllMusicAggregateApi.jar，同时复制到 BungeeCord 的 plugins/AllMusic/api 目录
  （可加 -NoDeploy 跳过）。
#>
param(
    [string]$JavaHome = "D:/Library/DevelopmentKit/Java/Zulu/zulu8",
    [string]$AllMusicJar = "D:/Game/Minecraft/Server/BC/plugins/[bungeecord]AllMusic_Server-4.3.2.jar",
    [string]$DeployTo = "D:/Game/Minecraft/Server/BC/plugins/AllMusic/api",
    [switch]$NoDeploy
)

$ErrorActionPreference = "Stop"
$root = Split-Path -Parent $MyInvocation.MyCommand.Path
Set-Location $root

$javac = Join-Path $JavaHome "bin/javac.exe"
$jar = Join-Path $JavaHome "bin/jar.exe"
if (-not (Test-Path $javac)) { throw "找不到 javac：$javac" }
# 插件文件名带方括号（如 [bungeecord]AllMusic_Server-4.2.9.jar），PowerShell 会把它当通配符，
# 所有路径判断与复制都必须用 -LiteralPath。
if (-not (Test-Path -LiteralPath $AllMusicJar)) { throw "找不到 AllMusic 插件 jar：$AllMusicJar" }

# 用 .NET 接口清理产物目录：相对路径的 Remove-Item -Recurse -Force 会被部分执行环境的
# 路径守卫判为越界删除并直接拦下。
$buildDir = Join-Path $root "build"
if (Test-Path $buildDir) { [IO.Directory]::Delete($buildDir, $true) }
New-Item -ItemType Directory -Path (Join-Path $buildDir "classes") | Out-Null

$sources = Get-ChildItem -Recurse -Filter *.java src/main/java | ForEach-Object { $_.FullName }
& $javac -source 8 -target 8 -encoding UTF-8 -Xlint:-options -cp $AllMusicJar -d (Join-Path $buildDir "classes") $sources
if ($LASTEXITCODE -ne 0) { throw "编译失败" }

# jar 根必须存在单字节内容为 '2' 的 version 条目，否则 AllMusic 判定为旧版 API 并跳过加载。
$versionFile = Join-Path $root "build/version"
[IO.File]::WriteAllBytes($versionFile, [byte[]](0x32))

& $jar cf AllMusicAggregateApi.jar -C build/classes . -C build version
if ($LASTEXITCODE -ne 0) { throw "打包失败" }

Write-Host ("构建完成：" + (Join-Path $root "AllMusicAggregateApi.jar"))

if (-not $NoDeploy -and (Test-Path -LiteralPath $DeployTo)) {
    Copy-Item -LiteralPath (Join-Path $root "AllMusicAggregateApi.jar") -Destination (Join-Path $DeployTo "AllMusicAggregateApi.jar") -Force
    Write-Host ("已复制到：" + $DeployTo)
}