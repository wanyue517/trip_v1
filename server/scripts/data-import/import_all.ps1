<#
.SYNOPSIS
    轻旅 Trip V1 · 全国 391 城独立数据一键导入脚本 (MySQL 8)
.EXAMPLE
    .\import_all.ps1 -DbHost 127.0.0.1 -Port 3306 -User root -Database qinglv_trip
#>
param(
    [string]$DbHost = "127.0.0.1",
    [int]$Port = 3306,
    [string]$User = "root",
    [string]$Password = "",
    [string]$Database = "qinglv_trip"
)

$ErrorActionPreference = "Stop"
$scriptDir = Split-Path -Parent $MyInvocation.MyCommand.Path

$files = @(
    "00_master_all_china_cities.sql",
    "01_batch_north_china.sql",
    "02_batch_northeast.sql",
    "03_batch_east_china_1.sql",
    "04_batch_east_china_2.sql",
    "05_batch_central_china.sql",
    "06_batch_south_china.sql",
    "07_batch_southwest.sql",
    "08_batch_northwest.sql",
    "09_intercity_corridors.sql",
    "10_scenic_anchors_and_classic_routes.sql",
    "11_booking_rules_and_scheduled_jobs.sql",
    "12_supplement_36_cities_from_level3.sql",
    "13_supplement_osm_t1_pois.sql"
)

if (-not $Password) {
    $sec = Read-Host "请输入 MySQL 用户 [$User] 的密码" -AsSecureString
    $bstr = [System.Runtime.InteropServices.Marshal]::SecureStringToBSTR($sec)
    $Password = [System.Runtime.InteropServices.Marshal]::PtrToStringAuto($bstr)
}

foreach ($f in $files) {
    $fullPath = Join-Path $scriptDir $f
    if (-not (Test-Path $fullPath)) {
        throw "未找到脚本文件: $fullPath"
    }
    Write-Host "[IMPORT] 正在导入 $f ..." -ForegroundColor Cyan
    Get-Content -Path $fullPath -Encoding UTF8 -Raw | mysql -h $DbHost -P $Port -u $User "-p$Password" --default-character-set=utf8mb4 $Database
    if ($LASTEXITCODE -ne 0) {
        throw "导入失败: $f (ExitCode=$LASTEXITCODE)"
    }
    Write-Host "[OK] $f 导入完成" -ForegroundColor Green
}

Write-Host "`n全部 14 份独立 SQL（391 城 / 1,955 精选 + 7,440 OSM_T1 增量景点）导入完成！请前往管理后台「天气看板」点击「立即同步全量天气」。" -ForegroundColor Green
