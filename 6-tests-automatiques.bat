@echo off
chcp 65001 >nul
cd /d "%~dp0"
java -Dfile.encoding=UTF-8 -Dstdout.encoding=UTF-8 -Dstderr.encoding=UTF-8 -cp serveur\target\serveur.jar tn.fstsbz.restou.serveur.tests.VerificationExigences
