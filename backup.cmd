rem copy ..\project\divan\data\orphan_kvants.ods .
rem 7z u -p orion_2023_06_10_001 *.odt *.ods *.html *.txt *.klc

rem 7z u -p "orion_%DATE:~2,2%.%DATE:~5,2%.%DATE:~-4%_001" *.odt *.ods *.html *.txt *.klc


rem echo "orion_%DATE:~2,2%.%DATE:~5,2%.%DATE:~-4%_001"


for /f "tokens=2 delims==" %%G in ('wmic os get localdatetime /value') do set datetime=%%G

set year=%datetime:~0,4%
set month=%datetime:~4,2%
set day=%datetime:~6,2%

echo %year%/%month%/%day%

for /f "tokens=1-2 delims=/:" %%a in ("%TIME%") do (set mytime=%%a_%%b)

set fileName="dscw2_%year%_%month%_%day%__%mytime%"

echo %fileName%

7z u -r -xr!data_runtime -xr!logs -xr!out -p %fileName%

copy %filename%.7z y:\archive\
copy %filename%.7z c:\users\dsodo\OneDrive\Backup\

del %filename%.7z





