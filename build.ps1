<#
.SYNOPSIS
    Baut HealthLog ueber apk-builder und haengt die native Bruecke
    an (Backup als Datei, Teilen-Menue).
.DESCRIPTION
    Aufbau wie gym-coach\build.ps1. apps\HealthLog unter apk-builder wird bei
    jedem Lauf per -Force neu aus dem Template erzeugt, der Patch laeuft
    deshalb jedes Mal erneut. Throw-Guards: Aendert sich das Template, bricht
    der Build laut ab, statt still eine APK ohne Bruecke zu bauen.

    - android-src\FileBridge.java wird mit dem echten Paketnamen kopiert.
    - MainActivity: Bruecke "HlAndroid" registrieren und onActivityResult
      an FileBridge.onResult() weiterleiten.

    Mit -Release landet die signierte APK zusaetzlich als
    dist\healthlog-<Version>.apk (aeltere dist-APKs werden entfernt).
.EXAMPLE
    .\build.ps1 -VersionName 1.1 -VersionCode 2 -Release
#>
[CmdletBinding()]
param(
    [string]$VersionName = '2.17.2',
    [int]$VersionCode = 39,
    [switch]$Release,
    [switch]$Install
)

$ErrorActionPreference = 'Stop'

# javac lehnt eine UTF-8-BOM ab; PS 5.1 schreibt mit -Encoding utf8 immer eine.
$Utf8NoBom = New-Object System.Text.UTF8Encoding($false)
function Write-TextNoBom {
    param([string]$Path, [string]$Content)
    [System.IO.File]::WriteAllText($Path, $Content, $Utf8NoBom)
}
function Replace-Once {
    param([string]$Text, [string]$Needle, [string]$Replacement, [string]$What)
    $idx = $Text.IndexOf($Needle)
    if ($idx -lt 0) {
        throw "Patchziel '$What' nicht gefunden - hat sich das apk-builder-Template geaendert?"
    }
    return $Text.Substring(0, $idx) + $Replacement + $Text.Substring($idx + $Needle.Length)
}

$ProjectRoot = $PSScriptRoot
$ApkBuilder  = "D:\claude code projects\apk-builder"
$PackageId   = "com.daniel.healthlog"
$AppName     = "HealthLog"
$appDir      = Join-Path $ApkBuilder "apps\$AppName"

& "$ApkBuilder\new-app.ps1" -Name $AppName -PackageId $PackageId `
    -WebRoot (Join-Path $ProjectRoot 'web') `
    -Icon (Join-Path $ProjectRoot 'icon.xml') `
    -IconBackground "#12171E" -Portrait `
    -VersionName $VersionName -VersionCode $VersionCode -Force

$javaDir = Join-Path $appDir ("app\src\main\java\" + $PackageId.Replace('.', '\'))

# --- Health-OS-Tagesbericht: Briefkasten (HealthOsInbox) ----------------------
$manifestPath = Join-Path $appDir 'app\src\main\AndroidManifest.xml'
$manifest = [System.IO.File]::ReadAllText($manifestPath)
# Routinen (seit v1.4): die Apps, die HealthLog der Reihe nach oeffnet, sichtbar machen.
$manifest = Replace-Once $manifest '<application' @'
<uses-permission android:name="android.permission.KILL_BACKGROUND_PROCESSES" />
    <!-- Bildschirmzeit (seit v2.8): Freigabe erteilt Daniel selbst unter "Zugriff auf Nutzungsdaten" (ScreenTime.java) -->
    <uses-permission android:name="android.permission.PACKAGE_USAGE_STATS" tools:ignore="ProtectedPermissions" />
    <!-- Oura-Abruf (seit v1.6): einziger Netzzugriff, nur api/cloud.ouraring.com (OuraClient.java) -->
    <uses-permission android:name="android.permission.INTERNET" />
    <!-- Oura-Abruf morgens im Hintergrund (seit 2.12): nach Neustart neu planen (OuraBg.java) -->
    <uses-permission android:name="android.permission.RECEIVE_BOOT_COMPLETED" />
    <!-- Auftrag mit Netzbedingung (seit 2.17.2, OuraBgJob.java): ab Android 14 Pflicht -->
    <uses-permission android:name="android.permission.ACCESS_NETWORK_STATE" />
    <!-- Abend-Erinnerung (seit 2.15, Reminder.java): Android 13+ fragt einmal nach -->
    <uses-permission android:name="android.permission.POST_NOTIFICATIONS" />
    <!-- Health Connect nur lesen (seit 2.15, HealthData.java, Android 14+) -->
    <uses-permission android:name="android.permission.health.READ_STEPS" />
    <uses-permission android:name="android.permission.health.READ_WEIGHT" />
    <uses-permission android:name="android.permission.health.READ_BODY_FAT" />
    <uses-permission android:name="android.permission.health.READ_EXERCISE" />
    <uses-permission android:name="android.permission.health.READ_RESTING_HEART_RATE" />
    <uses-permission android:name="android.permission.health.READ_BLOOD_PRESSURE" />
    <queries>
        <package android:name="com.daniel.koerperlabor" />
        <package android:name="com.daniel.breathewell" />
        <package android:name="com.daniel.routinencoach" />
        <package android:name="com.daniel.sehkraft" />
        <package android:name="com.daniel.gymcoach" />
        <package android:name="com.daniel.rehacoach" />
        <package android:name="com.daniel.lichtblick" />
        <package android:name="com.daniel.sorgenkompass" />
        <package android:name="com.daniel.klangraum" />
        <package android:name="com.daniel.zirkus" />
        <package android:name="com.daniel.fundus" />
        <package android:name="com.daniel.morgenblatt" />
        <package android:name="com.daniel.einkaufsliste" />
        <package android:name="com.daniel.streamkalender" />
        <package android:name="com.daniel.icebreath" />
        <package android:name="com.daniel.merkzirkus" />
        <package android:name="com.daniel.denkzirkus" />
        <package android:name="com.daniel.speedreader" />
        <package android:name="com.daniel.intervaltimer" />
        <package android:name="com.daniel.lateintrainer" />
        <package android:name="com.daniel.vokabeltrainer" />
        <package android:name="com.anthropic.claude" />
    </queries>

    <application
'@.TrimEnd() '<application'
# Ruecksprung nach der Oura-Anmeldung (seit v1.6.2): Chrome oeffnet nur Activities mit BROWSABLE.
$manifest = Replace-Once $manifest '</intent-filter>' @'
</intent-filter>
            <intent-filter>
                <action android:name="android.intent.action.VIEW" />
                <category android:name="android.intent.category.DEFAULT" />
                <category android:name="android.intent.category.BROWSABLE" />
                <data android:scheme="healthlog" android:host="oura" />
            </intent-filter>
'@.TrimEnd() '</intent-filter>'
$manifest = Replace-Once $manifest '</activity>' @'
</activity>

        <!-- Essensfoto (seit 1.9): Kamera schreibt in eine Cache-Datei, nur mit Freigabe (MealPhoto.java) -->
        <provider
            android:name=".MealPhoto"
            android:authorities="${applicationId}.photo"
            android:exported="false"
            android:grantUriPermissions="true" />

        <!-- Oura-Abruf morgens im Hintergrund (seit 2.12, OuraBg.java) -->
        <receiver android:name=".OuraBg" android:exported="false">
            <intent-filter>
                <action android:name="android.intent.action.BOOT_COMPLETED" />
                <action android:name="android.intent.action.MY_PACKAGE_REPLACED" />
            </intent-filter>
        </receiver>

        <!-- Derselbe Abruf als Auftrag, sobald Netz da ist (seit 2.17.2, OuraBgJob.java) -->
        <service android:name=".OuraBgJob" android:exported="false" android:permission="android.permission.BIND_JOB_SERVICE" />

        <!-- Abend-Erinnerung (seit 2.15, Reminder.java) -->
        <receiver android:name=".Reminder" android:exported="false">
            <intent-filter>
                <action android:name="android.intent.action.BOOT_COMPLETED" />
                <action android:name="android.intent.action.MY_PACKAGE_REPLACED" />
            </intent-filter>
        </receiver>

        <!-- Health Connect verlangt eine Seite "warum diese Daten" (seit 2.15): zeigt HealthLog selbst -->
        <activity-alias
            android:name=".HealthPermissionsRationale"
            android:exported="true"
            android:targetActivity=".MainActivity"
            android:permission="android.permission.START_VIEW_PERMISSION_USAGE">
            <intent-filter>
                <action android:name="android.intent.action.VIEW_PERMISSION_USAGE" />
                <category android:name="android.intent.category.HEALTH_PERMISSIONS" />
            </intent-filter>
        </activity-alias>

        <!-- Briefkasten fuer den Tagesbericht: nur Apps mit derselben Signatur (HealthOsInbox.java) -->
        <provider
            android:name=".HealthOsInbox"
            android:authorities="com.daniel.healthlog.inbox"
            android:exported="true" />
'@.TrimEnd() '</activity>'
if ($manifest.IndexOf('xmlns:tools=') -lt 0) {
    $manifest = Replace-Once $manifest 'xmlns:android="http://schemas.android.com/apk/res/android"' 'xmlns:android="http://schemas.android.com/apk/res/android" xmlns:tools="http://schemas.android.com/tools"' 'manifest-Namespace tools'
}
Write-TextNoBom -Path $manifestPath -Content $manifest
foreach ($f in 'HealthOsInbox', 'BackupHub', 'OuraClient', 'OuraBg', 'OuraBgJob', 'HlAi', 'MealPhoto', 'ScreenTime', 'Reminder', 'HealthData') {
    $src = [System.IO.File]::ReadAllText((Join-Path $ProjectRoot "android-src\$f.java"))
    $src = Replace-Once $src 'package __PACKAGE__;' "package $PackageId;" "package-Platzhalter in $f"
    Write-TextNoBom -Path (Join-Path $javaDir "$f.java") -Content $src
}

# --- Gradle: AndroidX + ML Kit GenAI (Gemini Nano, seit 1.9), minSdk 26 -------
$propsPath = Join-Path $appDir 'gradle.properties'
$props = [System.IO.File]::ReadAllText($propsPath)
$props = Replace-Once $props 'android.useAndroidX=false' 'android.useAndroidX=true' 'useAndroidX'
Write-TextNoBom -Path $propsPath -Content $props
$gradlePath = Join-Path $appDir 'app\build.gradle.kts'
$gradle = [System.IO.File]::ReadAllText($gradlePath)
$gradle = Replace-Once $gradle 'minSdk = 24' 'minSdk = 26' 'minSdk'
$gradle = Replace-Once $gradle 'dependencies {' @'
dependencies {
    // Gemini Nano auf dem Geraet (ML Kit GenAI Prompt API, nutzt Android AICore) fuers Essensfoto
    implementation("com.google.mlkit:genai-prompt:1.0.0-beta5")
'@.TrimEnd() 'dependencies-Block'
Write-TextNoBom -Path $gradlePath -Content $gradle

# --- FileBridge.java -------------------------------------------------------
$bridge = [System.IO.File]::ReadAllText((Join-Path $ProjectRoot 'android-src\FileBridge.java'))
$bridge = Replace-Once $bridge 'package __PACKAGE__;' "package $PackageId;" 'package-Platzhalter'
Write-TextNoBom -Path (Join-Path $javaDir 'FileBridge.java') -Content $bridge

# --- MainActivity.java -----------------------------------------------------
$mainActivityPath = Join-Path $javaDir 'MainActivity.java'
$java = [System.IO.File]::ReadAllText($mainActivityPath)

$java = Replace-Once $java 'webView.setWebViewClient(new LocalWebViewClient());' @'
webView.setWebViewClient(new LocalWebViewClient());

        // Native Bruecke: siehe health-logger\android-src\FileBridge.java.
        fileBridge = new FileBridge(this, webView);
        webView.addJavascriptInterface(fileBridge, "HlAndroid");
'@.TrimEnd() 'setWebViewClient'

$java = Replace-Once $java '    /** Haelt lokale Seiten im WebView' @'
    // ---- Native Bruecke (eingefuegt von health-logger\build.ps1) ----
    private FileBridge fileBridge;

    @SuppressWarnings("deprecation")
    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (fileBridge != null) fileBridge.onResult(requestCode, resultCode, data);
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, String[] permissions, int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        if (fileBridge != null) fileBridge.onPerm(requestCode);
    }

    /** Haelt lokale Seiten im WebView
'@ 'LocalWebViewClient-Kommentar'

Write-TextNoBom -Path $mainActivityPath -Content $java
Write-Host "  [ok] Native Bruecke eingebaut" -ForegroundColor Green

$buildArgs = @{ App = $AppName }
if ($Release) { $buildArgs.Release = $true }
if ($Install) { $buildArgs.Install = $true }
& "$ApkBuilder\build-apk.ps1" @buildArgs

if ($Release) {
    $latest = Get-ChildItem (Join-Path $ApkBuilder 'out') -Filter "$AppName-release-*.apk" |
        Sort-Object LastWriteTime -Descending | Select-Object -First 1
    if (-not $latest) { throw "Keine Release-APK in apk-builder\out gefunden" }
    $dist = Join-Path $ProjectRoot 'dist'
    if (-not (Test-Path $dist)) { New-Item -ItemType Directory -Path $dist | Out-Null }
    Get-ChildItem $dist -Filter 'healthlog-*.apk' | Remove-Item -Force
    $target = Join-Path $dist "healthlog-$VersionName.apk"
    Copy-Item $latest.FullName $target -Force
    Write-Host "  [ok] $target" -ForegroundColor Green
}
