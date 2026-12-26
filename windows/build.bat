@echo off
rem GX6 Remote - Windows host build script
rem Copyright (c) 2026 GeniusX6 (Adhip Pandey) - MIT licence
rem
rem Requires Visual Studio 2022 with the "Desktop development with C++"
rem workload. Run from a normal command prompt; this script finds MSVC
rem itself via vswhere. Output: gx6_host_windows.exe in this folder.
rem
rem STATUS: untested - written on a machine with no Windows toolchain.
setlocal

set "VSWHERE=%ProgramFiles(x86)%\Microsoft Visual Studio\Installer\vswhere.exe"
if not exist "%VSWHERE%" (
    echo ERROR: vswhere.exe not found. Install Visual Studio 2022 with the
    echo "Desktop development with C++" workload, then run this again.
    exit /b 1
)

for /f "usebackq tokens=*" %%i in (`"%VSWHERE%" -latest -products * -requires Microsoft.VisualStudio.Component.VC.Tools.x86.x64 -property installationPath`) do set "VSPATH=%%i"
if not defined VSPATH (
    echo ERROR: No Visual Studio install with the C++ toolset was found.
    exit /b 1
)

call "%VSPATH%\VC\Auxiliary\Build\vcvars64.bat" >nul
if errorlevel 1 (
    echo ERROR: vcvars64.bat failed.
    exit /b 1
)

cd /d "%~dp0"
echo Building gx6_host_windows.exe ...
cl /nologo /std:c++17 /EHsc /O2 /W3 /DUNICODE /D_UNICODE ^
   gx6_host_windows.cpp /Fe:gx6_host_windows.exe ^
   /link winhttp.lib d3d11.lib dxgi.lib windowscodecs.lib crypt32.lib ^
         user32.lib gdi32.lib ole32.lib
if errorlevel 1 (
    echo BUILD FAILED - see compiler errors above.
    exit /b 1
)

echo.
echo Built gx6_host_windows.exe
echo Try:  gx6_host_windows.exe --help
echo Dev:  gx6_host_windows.exe --relay localhost --port 8080 --allow-plaintext-dev
endlocal
