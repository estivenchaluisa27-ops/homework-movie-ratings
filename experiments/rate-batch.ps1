param(
    [string]$BaseUrl = 'http://localhost:18080',
    [string]$Name = 'immediate'
)

# Sends the same 20 ratings (4 movies x 5 customers, sequential) and records HTTP status and client latency.
$movies = 1, 2, 3, 4
$customers = 1, 2, 3, 4, 5
$starsBySequence = @(5, 4, 3, 5, 4, 4, 5, 2, 5, 3, 3, 4, 5, 2, 4, 5, 5, 4, 3, 1)
$resultsDirectory = Join-Path $PSScriptRoot 'results'
New-Item -ItemType Directory -Force -Path $resultsDirectory | Out-Null
$csvPath = Join-Path $resultsDirectory ("{0}.csv" -f $Name)
$rows = @()
$sequence = 0

foreach ($movieId in $movies) {
    foreach ($customerId in $customers) {
        $stars = $starsBySequence[$sequence]
        $body = @{ movieId = $movieId; customerId = $customerId; stars = $stars } | ConvertTo-Json -Compress
        $watch = [System.Diagnostics.Stopwatch]::StartNew()
        try {
            $response = Invoke-WebRequest -Uri ("{0}/api/movie-ratings" -f $BaseUrl) -Method Post -ContentType 'application/json' -Body $body -UseBasicParsing
            $status = [int]$response.StatusCode
        } catch {
            $status = [int]$_.Exception.Response.StatusCode
        }
        $watch.Stop()
        $sequence++
        $rows += [pscustomobject]@{
            sequence           = $sequence
            movieId            = $movieId
            customerId         = $customerId
            stars              = $stars
            status             = $status
            clientMilliseconds = $watch.ElapsedMilliseconds
            sentAtLocal        = (Get-Date).ToString('HH:mm:ss.fff')
        }
        Write-Output ("{0,2} movie={1} customer={2} stars={3} status={4} client={5}ms" -f $sequence, $movieId, $customerId, $stars, $status, $watch.ElapsedMilliseconds)
    }
}

$rows | Export-Csv -Path $csvPath -NoTypeInformation -Encoding UTF8
$accepted = @($rows | Where-Object { $_.status -eq 201 }).Count
$total = ($rows | Measure-Object -Property clientMilliseconds -Sum).Sum
Write-Output ("accepted={0}/{1} clientTotal={2}ms clientAverage={3}ms csv={4}" -f $accepted, $rows.Count, $total, [math]::Round($total / $rows.Count, 1), $csvPath)
