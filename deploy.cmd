@echo off
java --enable-native-access=ALL-UNNAMED -cp "lib/*" DeployStableCLI.java %*
