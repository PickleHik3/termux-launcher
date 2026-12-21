# Translations

The app is fully translated into Portuguese (`values-pt`, written as Brazilian Portuguese and served
to every Portuguese speaker), French (`values-fr`) and Russian (`values-ru`). The other `values-*`
folders are partial translations from upstream Termux and are left alone. The languages Android offers
for the app are in `app/src/main/res/xml/locales_config.xml`.

`scripts/check-translations.py` checks that every used text is there with its placeholders and plural
forms; `scripts/contract-tests.sh` runs it. A new text goes in the file with the same name as the
English one, even when the translation is the same word.

## Style

- Portuguese says *você*, French *vous*, Russian *vy*. Short titles, plain sentences,
  as in English.
- French has a no-break space before `: ; ? !` and inside `« »`, and the curly apostrophe.
- Labels on chips, tabs and buttons have little room. Prefer a shorter word to a wrapped line.
- An English word that appears in two places with two meanings (Clear: the Look, the weather, the
  button) gets the translation each place needs.
- Text quoted from another label (a settings path, a button named in help) matches that label exactly.

## Words

These stay in English: Dock, Look, Trmx, Workspace, Wayland
Display, X11 Display, Leader, wakelock, Shizuku, terl.conf, and every command, file and model name.

| English | Portuguese | French | Russian |
|---|---|---|---|
| app | app | appli | приложение |
| app drawer | gaveta de apps | tiroir d’applis | меню приложений |
| benchmark | teste | test | тест |
| clipboard | área de transferência | presse-papiers | буфер обмена |
| desktop | desktop | bureau | рабочий стол |
| display (Linux) | display | affichage; the place is Display | дисплей |
| Edit mode | modo de edição | mode d’édition | режим правки |
| glass | vidro | verre | стекло |
| glance | resumo | aperçu | сводка |
| Home | Início | accueil | главный экран |
| icon pack | pacote de ícones | pack d’icônes | набор значков |
| launcher | launcher | lanceur | лаунчер |
| layout (Dock, keyboard) | layout | disposition | раскладка |
| Overview | Visão geral | Vue d’ensemble | Обзор |
| page bar | barra de páginas | barre de pages | полоса страниц |
| pane | painel | panneau | панель |
| pinned | fixado | épinglé | закреплённый |
| row (Dock) | linha | rangée | ряд |
| session | sessão | session | сеанс |
| Settings | Configurações | Paramètres | настройки |
| shell | shell | shell | оболочка |
| status bar | barra de status | barre d’état | строка состояния |
| tap | toque | appuyez | нажмите |
| wallpaper | papel de parede | fond d’écran | обои |
| window | janela | fenêtre | окно |
