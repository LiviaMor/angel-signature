# Gera o programa do Angel Signature para Windows, com o jpackage (JDK 17+).
# O resultado traz o Java embutido: quem usa nao precisa de Java, Maven nem Docker.
#
# Uso (PowerShell, na pasta do projeto):
#   powershell -ExecutionPolicy Bypass -File scripts\gerar-executavel.ps1 [-Tipo app-image|exe|msi]
#
#   app-image (padrao): pasta pronta para rodar, compactada em .zip. Nao precisa de nada extra.
#   exe ou msi: instalador com atalho no menu Iniciar. Exige o WiX Toolset 3
#               (https://wixtoolset.org) instalado e no PATH.
#
# Saida: target\executavel\

param([ValidateSet("app-image", "exe", "msi")][string]$Tipo = "app-image")
$ErrorActionPreference = "Stop"
Set-Location (Join-Path $PSScriptRoot "..")

foreach ($cmd in "java", "mvn", "jpackage") {
    if (-not (Get-Command $cmd -ErrorAction SilentlyContinue)) {
        throw "'$cmd' nao encontrado. Instale o JDK 17+ (traz o jpackage) e o Maven."
    }
}

$versao = ([xml](Get-Content pom.xml)).project.version
$jar = "angel-signature-$versao.jar"

Write-Host "Compilando e juntando as dependencias..."
mvn -q -DskipTests clean package dependency:copy-dependencies `
    "-DincludeScope=runtime" "-DoutputDirectory=target/pacote"
if ($LASTEXITCODE -ne 0) { throw "Falha no Maven." }
Copy-Item "target\$jar" "target\pacote\"

$opcoes = @(
    "--type", $Tipo,
    "--name", "AngelSignature",
    "--app-version", $versao,
    "--vendor", "Anjos Tecnologia",
    "--description", "Assinatura eletronica de documentos PDF (Angel Signature)",
    "--input", "target\pacote",
    "--main-jar", $jar,
    "--main-class", "sica.Aplicacao",
    "--java-options", "-Dfile.encoding=UTF-8",
    # Abre uma janela de terminal com o log; fechar a janela encerra o programa.
    "--win-console",
    "--dest", "target\executavel"
)
if ($Tipo -ne "app-image") {
    $opcoes += @("--win-menu", "--win-shortcut", "--win-dir-chooser")
}

Write-Host "Empacotando (windows, $Tipo)..."
if (Test-Path target\executavel) { Remove-Item -Recurse -Force target\executavel }
jpackage @opcoes
if ($LASTEXITCODE -ne 0) { throw "Falha no jpackage." }

if ($Tipo -eq "app-image") {
    Compress-Archive -Path "target\executavel\AngelSignature" `
        -DestinationPath "target\executavel\AngelSignature-$versao-windows.zip" -Force
}

Write-Host ""
Write-Host "Pronto: target\executavel\"
Write-Host "Ao abrir AngelSignature.exe, o programa cria a pasta AngelSignature do usuario"
Write-Host "(configuracao, banco, certificados e log) e abre o painel no navegador."
