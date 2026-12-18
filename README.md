# Z-Library Catalog pro Android

Samostatný zdrojový projekt v Javě 17, bez KOReaderu. Minimální verze je Android 8 (API 26). Jde o základní katalog, nikoli čtečku nebo správce stahování.

## Otevření v Android Studiu

1. Rozbal ZIP. V Android Studiu zvol **File > Open** a otevři složku `ZLibraryCatalog`, ve které je `settings.gradle`.
2. Projekt používá Android Gradle Plugin 8.9.2, Gradle 8.14.9 a Android SDK Platform 35. Nainstaluj SDK 35 přes **Tools > SDK Manager**. V nastavení **Build, Execution, Deployment > Build Tools > Gradle** použij JDK 17, JDK 21 nebo JDK 25.
3. Po Gradle Sync vyber emulátor nebo telefon a stiskni **Run**. Alternativně v kořeni projektu spusť `gradle :app:assembleDebug`.
4. Při prvním spuštění v Nastavení zadej ověřenou HTTPS doménu nebo zvol **Zkontrolovat server a najít alternativy**. Odpověď API potvrzuje dostupnost, nikoli vlastníka domény. Přihlaš se až po ověření, že doméně důvěřuješ.

## Funkce a bezpečnost

- Přihlášení e-mailem a heslem. Heslo se neukládá. Volba zapamatování ukládá jen ID a klíč relace šifrované pomocí AES-256-GCM s klíčem v Android Keystore. Doména je součástí autentizovaných dat. Odhlášení maže lokální klíč i relaci, nikoli relaci na serveru.
- Vyhledávání knih a článků, výběr více jazyků a formátů, řazení a další stránky výsledků. Filtr formátu se u článků neposílá.
- Discover: populární a doporučené knihy. Detail: metadata a anotace, pokud je API vrátí.
- Kontrola serveru při otevření a každých pět minut v popředí, pokud je zapnutá. Alternativy lze vyhledat ručně. Změna domény vyžaduje potvrzení a nové přihlášení. Kontroly dostupnosti ani přesměrování neposílají heslo či klíč relace na jiný server.

## Import existující relace

1. V Nastavení zvol ověřenou HTTPS doménu, na které je otevřená tvoje vlastní relace v prohlížeči.
2. Na obrazovce Přihlášení vyber **Použít existující relaci** a vlož jednotlivé hodnoty cookies `remix_userid` a `remix_userkey`. Aplikace sama nečte cookies prohlížeče ani schránku.
3. Stiskni **Ověřit a přihlásit se**. Aplikace ověří relaci na `/eapi/user/profile` bez volání přihlašovacího API a bez následování přesměrování. Pokud server relaci nepotvrdí, aplikace ji neuloží. Při zapnutém zapamatování se použije stávající šifrování v Android Keystore.

## Ověření po sestavení

1. Vyzkoušej chybné a následně platné přihlášení na ověřené doméně.
2. Vyhledej titul, zvol češtinu a EPUB, otevři detail a zkus další stránku. Zkontroluj obě karty Discover.
3. Ukonči aplikaci a otevři ji znovu se zapamatováním i bez něj. Ověř odhlášení a to, že při změně domény je nutné nové přihlášení.

Prošla kontrola syntaxe Java, struktury manifestu a archivu. APK ani živé přihlášení nebyly v tomto prostředí otestovány. API je neoficiální a server může jednotlivé funkce změnit nebo odmítnout.

Síťová vrstva vychází z přiloženého KOReader pluginu ZlibraryKO/zlibrary.koplugin. Součástí je původní licence AGPL-3.0 a seznam domén z pluginu.
