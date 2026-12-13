[CmdletBinding()]
param(
    [string]$HostName,
    [int]$Port,
    [string]$Database,
    [string]$Username,
    [string]$Password,
    [string]$AdminUsername,
    [string]$AdminPassword,
    [string]$DevEmail,
    [string]$DevPassword,
    [switch]$Force
)

$ErrorActionPreference = 'Stop'
$repositoryRoot = Split-Path -Parent $PSScriptRoot
$environmentFile = Join-Path $repositoryRoot '.env'
$fileSettings = @{}

if (Test-Path -LiteralPath $environmentFile) {
    foreach ($line in Get-Content -LiteralPath $environmentFile) {
        if ($line -match '^\s*([A-Za-z_][A-Za-z0-9_]*)\s*=\s*(.*?)\s*$') {
            $key = $matches[1]
            $value = $matches[2]
            if ($value.Length -ge 2 -and
                (($value.StartsWith('"') -and $value.EndsWith('"')) -or
                 ($value.StartsWith("'") -and $value.EndsWith("'")))) {
                $value = $value.Substring(1, $value.Length - 2)
            }
            $fileSettings[$key] = $value
        }
    }
}

function Resolve-Setting {
    param(
        [string]$ParameterValue,
        [string]$EnvironmentName,
        [string]$DefaultValue
    )

    if (-not [string]::IsNullOrWhiteSpace($ParameterValue)) {
        return $ParameterValue
    }

    $environmentValue = [Environment]::GetEnvironmentVariable($EnvironmentName, 'Process')
    if (-not [string]::IsNullOrWhiteSpace($environmentValue)) {
        return $environmentValue
    }

    if ($fileSettings.ContainsKey($EnvironmentName) -and
        -not [string]::IsNullOrWhiteSpace($fileSettings[$EnvironmentName])) {
        return $fileSettings[$EnvironmentName]
    }

    return $DefaultValue
}

$HostName = Resolve-Setting $HostName 'POSTGRES_HOST' 'localhost'
$portParameter = $null
if ($PSBoundParameters.ContainsKey('Port')) {
    $portParameter = [string]$Port
}
$portValue = Resolve-Setting $portParameter 'POSTGRES_PORT' '5432'
$Database = Resolve-Setting $Database 'POSTGRES_DB' 'vifarm'
$Username = Resolve-Setting $Username 'POSTGRES_USER' 'vifarm'
$Password = Resolve-Setting $Password 'POSTGRES_PASSWORD' ''
$AdminUsername = Resolve-Setting $AdminUsername 'POSTGRES_ADMIN_USER' $Username
$AdminPassword = Resolve-Setting $AdminPassword 'POSTGRES_ADMIN_PASSWORD' $Password
$DevEmail = Resolve-Setting $DevEmail 'VIFARM_DEV_EMAIL' ''
$DevPassword = Resolve-Setting $DevPassword 'VIFARM_DEV_PASSWORD' ''

$parsedPort = 0
if (-not [int]::TryParse($portValue, [ref]$parsedPort) -or
    $parsedPort -lt 1 -or $parsedPort -gt 65535) {
    throw "Invalid PostgreSQL port: $portValue"
}
$Port = $parsedPort
if ($Database -notmatch '^[A-Za-z_][A-Za-z0-9_]{0,62}$') {
    throw 'Database name must be 1-63 ASCII letters, digits, or underscores and cannot start with a digit.'
}
if ($Username -notmatch '^[A-Za-z_][A-Za-z0-9_]{0,62}$' -or
    $AdminUsername -notmatch '^[A-Za-z_][A-Za-z0-9_]{0,62}$') {
    throw 'PostgreSQL usernames must be 1-63 ASCII letters, digits, or underscores and cannot start with a digit.'
}
if ([string]::IsNullOrWhiteSpace($Password)) {
    throw 'Set POSTGRES_PASSWORD in .env or pass -Password.'
}

if (-not $Force) {
    $confirmation = Read-Host "Type RESET $Database to permanently delete and recreate this database"
    if ($confirmation -cne "RESET $Database") {
        throw 'Database reset canceled.'
    }
}

foreach ($commandName in @('psql', 'mvn', 'java')) {
    if (-not (Get-Command $commandName -ErrorAction SilentlyContinue)) {
        throw "Required command '$commandName' was not found in PATH."
    }
}

$environmentNames = @(
    'PGPASSWORD',
    'POSTGRES_USER',
    'POSTGRES_PASSWORD',
    'JDBC_DATABASE_URL',
    'SPRING_PROFILES_ACTIVE',
    'VIFARM_DEV_EMAIL',
    'VIFARM_DEV_PASSWORD'
)
$originalEnvironment = @{}
foreach ($name in $environmentNames) {
    $originalEnvironment[$name] = [Environment]::GetEnvironmentVariable($name, 'Process')
}

try {
    $env:PGPASSWORD = $AdminPassword
    $dropSql = "DROP DATABASE IF EXISTS `"$Database`" WITH (FORCE);"
    & psql --no-psqlrc --host $HostName --port $Port --username $AdminUsername `
        --dbname postgres --set ON_ERROR_STOP=1 --command $dropSql
    if ($LASTEXITCODE -ne 0) {
        throw 'Could not drop the database. Check the admin role and its CREATEDB permission.'
    }

    $createSql = "CREATE DATABASE `"$Database`" OWNER `"$Username`" ENCODING 'UTF8' TEMPLATE template0;"
    & psql --no-psqlrc --host $HostName --port $Port --username $AdminUsername `
        --dbname postgres --set ON_ERROR_STOP=1 --command $createSql
    if ($LASTEXITCODE -ne 0) {
        throw 'Could not create the database. Check that the owner role exists and the admin role has CREATEDB permission.'
    }

    $env:PGPASSWORD = $Password
    $schemaPath = Join-Path $repositoryRoot 'infra\db\reset-schema.sql'
    & psql --no-psqlrc --host $HostName --port $Port --username $Username `
        --dbname $Database --set ON_ERROR_STOP=1 --file $schemaPath
    if ($LASTEXITCODE -ne 0) {
        throw 'Schema creation failed. Review the PostgreSQL error above.'
    }

    $env:POSTGRES_USER = $Username
    $env:POSTGRES_PASSWORD = $Password
    $env:JDBC_DATABASE_URL = "jdbc:postgresql://${HostName}:$Port/$Database"
    $env:SPRING_PROFILES_ACTIVE = 'dev'
    if (-not [string]::IsNullOrWhiteSpace($DevEmail)) {
        $env:VIFARM_DEV_EMAIL = $DevEmail
    }
    if (-not [string]::IsNullOrWhiteSpace($DevPassword)) {
        $env:VIFARM_DEV_PASSWORD = $DevPassword
    }

    $pomPath = Join-Path $repositoryRoot 'services\core-service\pom.xml'
    $jarPath = Join-Path $repositoryRoot 'services\core-service\target\core-service-0.1.0.jar'
    & mvn -f $pomPath -DskipTests package
    if ($LASTEXITCODE -ne 0) {
        throw 'Core Service build failed; the development seed was not applied.'
    }

    & java -jar $jarPath '--server.port=0' '--spring.profiles.active=dev' `
        '--vifarm.database.setup-and-exit=true'
    if ($LASTEXITCODE -ne 0) {
        throw 'Database schema was created, but development seeding failed. Review the application error above.'
    }

    Write-Output "Database '$Database' was reset and initialized."
} finally {
    foreach ($name in $environmentNames) {
        [Environment]::SetEnvironmentVariable($name, $originalEnvironment[$name], 'Process')
    }
}
