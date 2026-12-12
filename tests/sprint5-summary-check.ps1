# PowerShell Test Script: Sprint 5 check (upload -> OCR -> Gemini summary -> status and history)
# Run from the repository root after "docker compose up -d --build". Needs a real GEMINI_API_KEY in .env.
# The summary text is never printed, only its length.
param(
    [string]$BaseUrl = "http://localhost/api/v1",
    [int]$TimeoutSeconds = 120
)

$ScriptDir = Split-Path -Parent $MyInvocation.MyCommand.Path
$HelloPdf = Join-Path $ScriptDir "sample-documents\HelloWorld.pdf"

Write-Host "=== Sprint 5: Upload HelloWorld.pdf, wait for the summary ===" -ForegroundColor Cyan

$response = curl.exe -s -X POST "$BaseUrl/documents/upload" -F "title=Sprint 5 Summary Check" -F "file=@$HelloPdf;type=application/pdf"
$documentId = ($response | ConvertFrom-Json).id
if (-not $documentId) {
    Write-Host "Upload failed: $response" -ForegroundColor Red
    exit 1
}
Write-Host "Uploaded document $documentId" -ForegroundColor Green

# Wait until the whole pipeline ran (OCR, then the summary), the status ends in REVIEW_PENDING
$document = $null
$status = ""
$deadline = (Get-Date).AddSeconds($TimeoutSeconds)
while ((Get-Date) -lt $deadline) {
    $document = curl.exe -s "$BaseUrl/documents/$documentId" | ConvertFrom-Json
    $status = $document.currentStatus
    if ($status -eq "REVIEW_PENDING") { break }
    Start-Sleep -Seconds 2
}
Write-Host "Status: $status"
if ($status -ne "REVIEW_PENDING") {
    Write-Host "Document did not reach REVIEW_PENDING within $TimeoutSeconds seconds" -ForegroundColor Red
    exit 1
}

# The summary must be stored (an invalid key ends in REVIEW_PENDING too, but without summary)
$failed = $false
if ([string]::IsNullOrWhiteSpace($document.summary)) {
    Write-Host "Summary is empty (check GEMINI_API_KEY in .env and the log of paperless-genai-worker)" -ForegroundColor Red
    $failed = $true
} else {
    Write-Host "Summary stored, length $($document.summary.Length) characters" -ForegroundColor Green
}

# The history must show the comment of the successful summary
$history = @(curl.exe -s "$BaseUrl/documents/$documentId/history" | ConvertFrom-Json)
if ($history.comment -contains "Summary generated") {
    Write-Host "History entry 'Summary generated' found" -ForegroundColor Green
} else {
    Write-Host "History entry 'Summary generated' NOT found (comments: $($history.comment -join ', '))" -ForegroundColor Red
    $failed = $true
}

if ($failed) { exit 1 }
Write-Host "Sprint 5 check passed" -ForegroundColor Cyan
