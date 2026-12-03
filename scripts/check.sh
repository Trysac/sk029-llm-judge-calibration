#!/bin/sh
set -eu
cd "$(dirname "$0")/.."
'java' 'scripts/Gradle.java' '--quiet' 'dependencies'
'java' 'scripts/Check.java'
