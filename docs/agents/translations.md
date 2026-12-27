# Translations

The app is fully translated into Portuguese (`values-pt`, written as Brazilian Portuguese and served
to every Portuguese speaker), French (`values-fr`), Russian (`values-ru`), Spanish (`values-es`, one
neutral text for Spain and Latin America) and German (`values-de`). The other `values-*` folders are
partial translations from upstream Termux and are left alone. The languages Android offers for the
app are in `app/src/main/res/xml/locales_config.xml`.

`scripts/check-translations.py` checks that every used text is there with its placeholders and plural
forms; `scripts/contract-tests.sh` runs it. A new text goes in the file with the same name as the
English one, even when the translation is the same word.

## Style

- Portuguese says *você*, French *vous*, Russian *vy*, Spanish *tú*, German *du*. Short titles, plain
  sentences, as in English.
- French has a no-break space before `: ; ? !` and inside `« »`, and the curly apostrophe.
- Spanish quotes with “ ”, German with „ “. German puts a quoted label in quotes („Darstellung“);
  Spanish names it with its capital letter alone.
- Labels on chips, tabs and buttons have little room. Prefer a shorter word to a wrapped line. A
  settings page's title fits about 20 characters.
- German calls the key Ctrl, as the launcher keyboard's own key does, not Strg.
- A declared setting (`SettingDeclarations`) with a row in Settings gets its name and line in
  `TrmxSettingWords`; the declaration's English alone shows in English everywhere.
- An English word that appears in two places with two meanings (Clear: the Look, the weather, the
  button) gets the translation each place needs.
- Text quoted from another label (a settings path, a button named in help) matches that label exactly.

## Words

These stay in English: Dock, Look, Trmx, Workspace, Wayland
Display, X11 Display, Leader, wakelock, Shizuku, terl.conf, and every command, file and model name.

| English | Portuguese | French | Russian | Spanish | German |
|---|---|---|---|---|---|
| app | app | appli | приложение | app | App |
| app drawer | gaveta de apps | tiroir d’applis | меню приложений | cajón de apps | App-Drawer |
| benchmark | teste | test | тест | prueba | Leistungstest |
| clipboard | área de transferência | presse-papiers | буфер обмена | portapapeles | Zwischenablage |
| desktop | desktop | bureau | рабочий стол | escritorio | Desktop |
| display (Linux) | display | affichage; the place is Display | дисплей | pantalla de Linux; the place is Display | Display |
| edition (Nix, Trmx) | edição | édition | редакция; версия is a version number | edición | Edition |
| Edit mode | modo de edição | mode d’édition | режим правки | modo de edición | Bearbeitungsmodus |
| glass | vidro | verre | стекло | cristal | Glas |
| glance | resumo | aperçu | сводка | resumen | Überblick |
| Home | Início | accueil | главный экран | Inicio | Home; the home screen is Startbildschirm |
| icon pack | pacote de ícones | pack d’icônes | набор значков | paquete de iconos | Symbolpaket |
| launcher | launcher | lanceur | лаунчер | launcher | Launcher |
| layout (Dock, keyboard) | layout | disposition | раскладка | diseño (Dock), distribución (keyboard) | Anordnung (Dock), Layout (keyboard) |
| Overview | Visão geral | Vue d’ensemble | Обзор | Vista general | Übersicht |
| page bar | barra de páginas | barre de pages | полоса страниц | barra de páginas | Seitenanzeige |
| pane | painel | panneau | панель | panel | Bereich |
| pinned | fixado | épinglé | закреплённый | fijado | angeheftet |
| row (Dock) | linha | rangée | ряд | fila | Reihe |
| session | sessão | session | сеанс | sesión | Sitzung |
| Settings | Configurações | Paramètres | настройки | Ajustes | Einstellungen |
| shell | shell | shell | оболочка | shell | Shell |
| status bar | barra de status | barre d’état | строка состояния | barra de estado | Statusleiste |
| tap | toque | appuyez | нажмите | toca | tippen |
| wallpaper | papel de parede | fond d’écran | обои | fondo de pantalla | Hintergrundbild |
| window | janela | fenêtre | окно | ventana | Fenster |
