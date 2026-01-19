@echo off
java --enable-native-access=ALL-UNNAMED -cp "lib/*" BuildStableCLI.java %*
