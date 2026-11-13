# Test-Signaturschlüssel

`dictatedroid-test.jks` ist ein **öffentlicher Test-Schlüssel** (Alias `dictatedroid-test`,
Passwort `dictatedroid`). Er liegt absichtlich im Repository: Jeder Build – lokal, in der CI
und im Release-Workflow – ist damit gleich signiert, sodass sich Teststände ohne
Deinstallieren überspielen lassen.

Er bietet **keinen Schutz**: Jeder kann damit eine APK signieren, die Android als Update
dieser Testversion annimmt. Installiere deshalb nur APKs aus einer Quelle, der du traust.
Für eine echte Veröffentlichung braucht es einen privaten Schlüssel, der nicht im
Repository liegt; der Wechsel erfordert dann eine einmalige Neuinstallation.
