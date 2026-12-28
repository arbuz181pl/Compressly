# Builds windows/build/Compressly.exe with the C# compiler that is part of Windows.
# The only download is Microsoft's WebView2 package from nuget.org.
param([string]$Package = '')
$ErrorActionPreference = 'Stop'
$here = $PSScriptRoot
$site = Join-Path (Split-Path $here) 'docs'
$out = Join-Path $here 'build'
$version = '1.0.4443.33'
New-Item -ItemType Directory -Force $out | Out-Null

if (-not $Package) {
    $Package = Join-Path $out "webview2-$version"
    if (-not (Test-Path $Package)) {
        [Net.ServicePointManager]::SecurityProtocol = 'Tls12'
        Invoke-WebRequest "https://api.nuget.org/v3-flatcontainer/microsoft.web.webview2/$version/microsoft.web.webview2.$version.nupkg" -OutFile "$Package.zip" -UseBasicParsing
        Expand-Archive "$Package.zip" $Package
    }
}
$core = "$Package\lib\net462\Microsoft.Web.WebView2.Core.dll"
$forms = "$Package\lib\net462\Microsoft.Web.WebView2.WinForms.dll"
$loader = "$Package\runtimes\win-x64\native\WebView2Loader.dll"
foreach ($file in $core, $forms, $loader) {
    $signature = Get-AuthenticodeSignature $file
    if ($signature.Status -ne 'Valid' -or $signature.SignerCertificate.Subject -notmatch 'O=Microsoft Corporation') { throw "Not signed by Microsoft: $file" }
}

$options = @(
    '/nologo', '/target:winexe', '/platform:x64', '/optimize+', '/warnaserror+', "/out:$out\Compressly.exe",
    "/win32icon:$here\icon.ico", "/win32manifest:$here\app.manifest", "/reference:$core", "/reference:$forms",
    '/reference:System.Windows.Forms.dll', '/reference:System.Drawing.dll', "$here\Compressly.cs"
)
foreach ($file in $core, $forms, $loader) { $options += "/resource:$file,lib/" + (Split-Path $file -Leaf) }
# The pages; pictures and the clip that only the website shows stay out.
$skip = 'media\\(demo\.|banner|card|home|studio|speed|stickers|export|saved)'
Get-ChildItem $site -Recurse -File | Where-Object { $_.FullName -notmatch $skip } | ForEach-Object {
    $options += "/resource:$($_.FullName),site/" + $_.FullName.Substring($site.Length + 1).Replace('\', '/')
}
& "$env:windir\Microsoft.NET\Framework64\v4.0.30319\csc.exe" $options
if ($LASTEXITCODE) { throw "csc failed: $LASTEXITCODE" }
Get-Item "$out\Compressly.exe" | Select-Object Name, Length
