# ArtCore Music Mobile

Музыкальный плеер для Android в стиле [ArtCore Music](https://github.com/Ruf790/artcore-music) и [ArtCore Music Remote](https://github.com/Ruf790/artcore-music-remote): красная шапка, альбомы с обложками, большая красная ⏯. Музыка играет на самом телефоне, через движок VLC, поэтому открываются все форматы.

*A music player for Android in the style of ArtCore Music. English below.*

## Возможности

- **Плейлисты-вкладки**, как в ArtCore Music: папки и отдельные файлы добавляются в плейлист, треки сгруппированы по альбомам, у каждого миниатюра обложки. Поиск по треку, исполнителю, альбому и папке. Долгое нажатие на трек открывает меню «Играть следующим», «Добавить в плейлист» и «Убрать из плейлиста».
- **Все форматы**: FLAC, APE, WavPack, DSD (DSF/DFF), ALAC, MP3, AAC/M4A, Ogg, Opus, WAV/AIFF, WMA, MPC, TAK, TTA, MKA, AC3/DTS, трекерная музыка. Теги читаются при добавлении; если тегов нет, название берётся из имени файла («01 - Исполнитель - Трек»).
- **Обложки**: картинка внутри файла или cover.jpg / folder.jpg в папке.
- **CUE**: альбом одним файлом (FLAC / APE / WAV + .cue) превращается в отдельные треки; .cue в UTF-8 и Windows-1251 читаются оба. Если в .cue написано «album.wav», а рядом лежит «album.flac», файл всё равно найдётся.
- **ReplayGain** (по трекам или по альбомам), **моно**, **скорость** 0.5×–2× без изменения высоты звука, **плавная пауза и старт** (настройки и кнопка «1×» в «Сейчас играет»).
- **Плейлисты**: сортировка (по папке, названию, исполнителю, альбому, длительности, имени файла, в обратном порядке), ручной порядок перетаскиванием, импорт и экспорт .m3u / .m3u8. При импорте файлы ищутся в уже добавленных папках.
- **Волна вместо полоски перемотки**, как в SoundCloud: строится один раз для каждого файла и хранится в кеше. MP3, FLAC, AAC, Ogg и Opus декодирует Android, APE, WavPack, DSD и другие — VLC. Для треков из CUE берётся их кусок файла.
- **Интерфейс как у AIMP**: внизу мини-плеер с ⏮ ⏯ ⏭ и панель ＋ · выбор · сортировка · 🔍 · ⋮. В шапке сводка «66 / 6:02:30 / 2,36 GB». Группы сворачиваются (⌄⌃), группировка по альбому, папке, исполнителю или без групп. У трека подробная строка «FLAC :: 44 kHz :: 934 kbps :: Stereo :: 37,42 MB» и меню ⋮.
- **Режим выбора**: долгое нажатие или ☑. Можно выбрать всё или инвертировать выбор, а выбранные треки убрать, добавить в очередь, вставить после играющего, отправить в плейлист, поделиться, удалить файлы.
- **Очередь** («Добавить в очередь», «Вставить после играющего», экран «Очередь»), **информация о треке и плейлисте**, **поиск перемещённых файлов**, **мелодия звонка**, **удаление файлов с устройства**.
- **Интернет-радио**: ＋ → «Добавить URL» или «Плейлист по URL» (.pls / .m3u). В эфире видно название текущего трека.
- **Обзор папок** с галочками: добавлять отдельные подпапки и файлы.
- **A-B повтор**: кнопка «A-B» в «Сейчас играет». Первое нажатие ставит A, второе B, после этого кусок крутится по кругу, на полосе он подсвечен. Третье нажатие выключает повтор.
- **Плавный переход между треками** (кроссфейд) на 1–10 с: следующий трек начинается на втором плеере, пока текущий затихает. Не включается между треками одного альбома и CUE (сведённые миксы не режутся) и для радио.
- **Запись эфира**: ⏺ в «Сейчас играет» у станции. Поток сохраняется как есть, без перекодирования (MP3 / AAC / Ogg), в Music/ArtCore Radio/<станция>, одним файлом или по трекам, по названиям из эфира.
- **★ Избранное, «Недавно играло», «Чаще всего»** в меню ☰. Трек засчитывается после половины или 4 минут, как в Last.fm.
- **Жесты в «Сейчас играет»**: свайп по обложке влево и вправо листает треки, двойное касание справа и слева перематывает на 10 секунд, свайп вниз закрывает экран.
- **Виджеты**: широкая красная полоса и квадрат с обложкой, на обоих ⏮ ⏯ ⏭. Касание открывает приложение.
- **Резервная копия** (☰ → Настройки): плейлисты, станции, ★, история, закладки, эквалайзер и настройки в одном файле. После переустановки или на другом телефоне приложение попросит указать папки с музыкой и само найдёт треки по имени и размеру.
- **Сейчас играет**: крупная обложка, формат («FLAC · 96 kHz · 5.1»), перемотка, случайный порядок, ⏮ ⏹ ⏯ ⏭, повтор (все / один), «Далее: …», цвета из обложки.
- **Эквалайзер**: 10 полос (31 Гц – 16 кГц, ±20 дБ), усиление, 18 пресетов VLC (Rock, Techno, Club, Full bass…), свой пресет. Двойное касание полосы сбрасывает её в 0.
- **Таймер сна**: 15–120 минут или «в конце трека»; последние 20 секунд музыка плавно затихает.
- **Метки в миксах**: 🔖 в «Сейчас играет» отмечает место, меток в треке может быть сколько угодно, у каждой своё название. Они видны флажками прямо на волне, касание рядом с флажком прыгает точно на метку, а строка над волной показывает, что играет сейчас. Все закладки собраны в меню ☰. Длинные треки (от 20 минут: миксы, лайв-сеты) сами продолжают играть с того места, где остановились.
- **Продолжение с места**: при новом запуске приложения последний трек ждёт на паузе с той же позиции.
- Уведомление и экран блокировки с обложкой и кнопками ⏮ ⏯ ⏹ ⏭; работают кнопки наушников, Bluetooth и автомобиля. При отключении наушников включается пауза, во время звонка музыка тоже встаёт на паузу.
- «Открыть с помощью» из файлового менеджера: файл сразу начинает играть.
- Светлая и тёмная тема, русский и английский язык. На планшетах список треков слева, «Сейчас играет» справа.

## Как добавить музыку

☰ → **Добавить папку** (или кнопка ＋ в шапке). В системном окне выберите папку с музыкой, например `Music`, и нажмите «Использовать эту папку». Подпапки читаются тоже. Разрешение на доступ к памяти не нужно: приложение видит только выбранные папки. Позже ⋮ → **Обновить папки** добавит новые файлы и уберёт удалённые.

## Сборка

Kotlin + Jetpack Compose (Material 3), minSdk 26, targetSdk 37, звук — [libVLC](https://code.videolan.org/videolan/vlc-android) 3.7. Под каждый тип процессора собирается отдельный APK, потому что libVLC весит около 25 МБ на тип: `ArtCoreMusicMobile-<версия>-arm64.apk` подходит почти всем телефонам, `-armv7.apk` — старым 32-битным.

`./gradlew assembleRelease` собирает APK, `./gradlew testDebugUnitTest` запускает тесты. В GitHub Actions: тесты, APK (артефакт и вложение в опубликованный релиз), скриншоты экранов с эмулятора (ветка `screenshots`).

Подпись релиза — ключом из секретов репозитория (`ANDROID_KEYSTORE_BASE64`, `ANDROID_KEYSTORE_PASSWORD`, `ANDROID_KEY_ALIAS`, `ANDROID_KEY_PASSWORD`). Если секретов нет, APK подписывается отладочным ключом из `keystore/debug.keystore`.

---

## English

A music player for Android in the style of ArtCore Music: playlists as tabs, filled from folders (picked with the system folder picker, no storage permission) or single files, grouped by album with covers; search; *Play next* / *Add to playlist* on a long press. Every format through libVLC (FLAC, APE, WavPack, DSD, ALAC, Opus, MPC, TAK …), CUE sheets (UTF-8 or Windows-1251), ReplayGain, mono, speed 0.5×–2× keeping the pitch, smooth pause and start; sorting, drag-and-drop order and .m3u import / export. Now playing with the big cover, the format, seek, shuffle, repeat, *Up next* and colours from the cover. A waveform seek bar (built once per file), ★ favourites, recently played and most played. A-B repeat, crossfade (1–10 s, not within an album or a CUE), recording the radio as it is sent (one file or by the titles from the station). AIMP-style interface: a bottom mini player and toolbar, collapsible groups, group by album / folder / artist, track details lines, multi-select, a queue, track and playlist info, find moved files, ringtones, deleting files, internet radio by URL or .pls / .m3u, and a folder browser. A 10-band equalizer with gain and VLC's 18 presets, a sleep timer with a fade-out, named marks in a track shown on the waveform, long tracks resume where they were left, and the last track waits paused when the app is opened again. Media notification and lock-screen controls, headset / Bluetooth / car buttons, pause when the headphones are unplugged, audio focus. Swipes over the cover (next / previous, down closes) and a double tap for ±10 s; two home screen widgets; a backup of everything in one file that finds the music again on another phone. *Open with* from file managers. Light and dark theme, Russian and English, a two-pane layout on tablets.

Build: `./gradlew assembleRelease` (one APK per processor type: `-arm64` for almost every phone, `-armv7` for old 32-bit ones); tests: `./gradlew testDebugUnitTest`.

License: GNU GPL v3, like ArtCore Music. libVLC is LGPL 2.1.
