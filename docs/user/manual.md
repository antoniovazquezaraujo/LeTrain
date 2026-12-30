# LeTrain - User Manual

Welcome to the official **LeTrain** manual. Here you will find everything you need to know to operate your railway network, manage the economy, and automate your trains, whether using the classic 2D terminal client or the modern 3D view.

## 🎥 Videotutorial / Gameplay

<iframe width="1120" height="630" src="https://www.youtube.com/embed/VwS9Gbu3ygw" title="LeTrain Trailer" frameborder="0" allow="accelerometer; autoplay; clipboard-write; encrypted-media; gyroscope; picture-in-picture; web-share" allowfullscreen></iframe>

---

## 🎮 Basic Controls

The game can be controlled via the keyboard in both its 2D and 3D versions. Below are the main keys and modes:

### Title cover, File menu and New Game
- The game opens with a **title cover**: in the 2D terminal, a full-colour braille picture of the train, drawn even when the terminal is smaller than the picture — it is centred and cropped, so lower the zoom if you want to see it whole; on dumb terminals with no colour the same picture is drawn as plain coloured dots over the terminal background. The 3D view paints a full-screen picture of the letter-train. Neither client shows a "press any key" hint: just press **any key** to continue to the **File menu** — neither client auto-starts a world, so **New** or **Load** is what starts your railway.
- Press **Esc** to open the **File** menu, with the same words in 2D and 3D: **New**, **Load**, **Save**, **Settings** and **Quit**. **Esc** closes the menu again and **Quit** leaves the game. At the boot menu, **Esc** goes back to the title cover.
  - **New** opens the **New Game** dialog: in 2D, seed, terrain proportions and the catalogue sections (see below); in 3D (V1), the seed and the terrain proportions. It is the way to start a game from the boot menu. With a game in progress it asks for confirmation first (the full Save/Discard/Cancel flow arrives later); the unsaved game is discarded.
  - In 3D, **Load** lists saved games with either a `.json` or a `.ltr` extension. Use **Import** in the editor for scenario scripts.
  - **Save** is disabled with the reason *no game in progress* until a game is running.
  - **Settings** opens the in-game **Settings** dialog in both clients while a game is running; at the boot menu it is disabled with *no game in progress*.
- In 3D, message dialogs take keyboard focus. Press **Esc** to dismiss the message and return to the previous control.
- The in-game **LeTrain Editor** no longer has `Save`/`Load` buttons: they live in the File menu. The console commands `save;`/`load;` still work.
- Console command **`new game;`** opens the same New Game dialog from the CLI in both clients.

#### New Game dialog (2D and 3D V1)
- In 2D, the **Terrain** tab opens first and keeps every terrain control: the seed, the **Water**/**Mountain** sliders, the **stacked bar** (as wide as the slider row) and the **preview**. The other tabs (**Game**, **Economy**, **Build**, **UI**) show the settings catalogue only. In 3D (V1) the dialog offers the seed and the two terrain sliders; the catalogue tabs and the preview arrive with later slices.
- **Seed**: a random seed is drawn when the dialog opens. It stays editable and copyable.
- **Terrain**: the rule is *water + mountain ≤ 95 %*: moving one slider clamps the other, so there is always at least 5 % of field. The 100 % **stacked bar** shows the water / field / mountain split.
- **Preview**: an adaptive **square** terrain sampler (same noise and calibrated thresholds as the world generator) drawn with half blocks, so the world keeps its 1:1 cell shape; the mountain is the game brown. It sits at the left edge and appears from **80×24**, growing with the terminal (16×16 cells at 80×24, 22×22 at 120×30: about a quarter of the section area, so it never takes over the dialog); below 80×24 the sliders and the bar stay.
- **Sections**: one **scrolling column** per tab, one field per row as `Name: value` (plus its unit; checkboxes for on/off options). Each page aligns its values after its own widest name (the Terrain values sit close to their labels), so the left gap is gone. A focused field is armed: typing replaces the whole value (moving the caret cancels that, Backspace clears it). No range hints on the rows: confirming an invalid value (**Enter**/Tab) keeps the previous one and opens a small box with the allowed range (`Allowed: 0..95`, `Allowed: 00:00..23:59`, `Minimum: 0`, `Maximum: 12`). **Start** builds the world with those values; **Cancel**/Esc leaves everything as it was.
- **Game tab**: besides the world settings it sets the clock origin of the new game: **Start day** (1..366, default 1) and **Start time** (`HH:MM`, default 08:00, accepted as `H:MM` or `HH:MM` and normalised to zero-padded `HH:MM` on confirm). They only apply when the world is created: a loaded game always continues at its saved date and time.
- **Keys**: **Alt+T/G/E/B/U** switch tabs by their letter (also **Ctrl+Tab**/**Ctrl+Shift+Tab** to cycle), **Alt+S** starts and **Alt+C**/**Esc** cancels. The dialog has a black background.

#### Settings dialog (2D and 3D)
- **File → Settings** opens it in both clients while a game is running (disabled with *no game in progress* at the boot menu). In 2D it uses the same form conventions as the New Game dialog: tabs by page, aligned values, Enter/Tab commits with a range tooltip. In 3D a category selector shows one page at a time, with the same words and actions and checkboxes for on/off options.
- Every row carries its state: green **●** *live* and yellow **●** *reapply* are editable (applying a changed *reapply* asks for confirmation first); red **●** *requires a new game* stays locked. Scenario-locked values (rare, scenario games only) render disabled too. A small colour legend at the bottom repeats the meanings.
- The **Terrain** page shows the running world's terrain parameters, read-only: both clients show the New Game terrain block (seed, Water/Mountain sliders, the three-colour bar and the map) filled with the running values and disabled. In 3D the map is the same square sampler rendered from the 3D world's day tones.
- **Apply** sends the editable values to the running game (invalid, new-game-only and scenario-locked values are listed with their reason and the dialog stays open). **Restore** puts the current values back. **New game** confirms and opens the New Game form prefilled with the form values. **Save as defaults** writes them into `letrain.cfg`. **Close** (or Esc) leaves.
- **Keys**: **Alt+A/R/N/S/C** for the actions and **Alt+T/G/E/B/U** for the tabs in both clients, and **Ctrl+Tab**/**Ctrl+Shift+Tab** cycles the tabs. **Tab**/arrows walk the fields of the active page and the footer, **Enter**/**Space** activate a focused button or toggle a focused checkbox and **Esc** closes. In 3D the focused control is highlighted with a background block; text fields follow the caret with the arrows.

### Navigation and Views
- **Arrow Keys (or h, j, k, l)**: Move the cursor freely or follow a track (Vim-style navigation).
- **Alt + Arrows (or Alt + h, j, k, l)**: Zoom and pan/orbit the camera.
- **Numbers (0-9)**: Enter a numeric multiplier (quantifier) to increase the speed and jump distance of the cursor. Pressing numbers overrides the current multiplier. Press **Spacebar** to return to moving 1 by 1.
- **Key 'a'**: Enter **Add** mode. This allows you to quickly add infrastructure:
  - **n**: Build Station
  - **e**: Build Sensor
  - **s**: Build Semaphore
  - **g**: Build Speed Signal
- **Key 'o'**: Instantly relocate the cursor to the currently selected train, station, fork, sensor, or speed signal; a brief white cross flashes around the cursor so you can spot it.
- **Key 'z'**: In 3D: Toggle between the three cameras (Perspective, Top-down, and Cab view). In 2D: Cycle the camera deadzone box.
- **Esc**: Open the **File** menu (`New`/`Load`/`Save`/`Settings`/`Quit`). Press it again to close the menu.
- **Key 'Z' (Shift+z)**: In 2D: Toggle camera pagination mode.
- **Key 'Tab'**: Cycle through the information bar visibility levels (Compact, Full, Hidden).

### Game Modes & Shortcuts
LeTrain is deeply modal. Pressing the following keys will switch your current interaction mode:
- **`r`**: **Rails Mode** (Default) - Build and delete tracks.
- **`a`**: **Add Mode** - Add infrastructure (Stations, Sensors, Semaphores).
- **`t`**: **Trains Mode** - Build new trains.
- **`d`**: **Drive Mode** - Drive and control trains.
- **`c`**: **Link Mode** - Couple wagons and locomotives.
- **`u`**: **Unlink Mode** - Uncouple wagons and locomotives.
- **`f`**: **Forks Mode** - Manage and flip track forks.
- **`s`**: **Semaphores Mode** - Manage semaphores.
- **`g`**: **Speed Signals Mode** - Manage speed limit signals.
- **`n`**: **Stations Mode** - Select and inspect stations.
- **`e`**: **Sensors Mode** - Select and inspect sensors.
- **`p`**: **Programming Mode** - Open the editor to write automation scripts.
- **`b`**: **Planning Mode** - Open the planned-works list and manage routes before building.
- **`:`**: **CLI Mode** - Open the command line interface.
- **`R`**: **Toggle Record/edit mode** (off by default). When enabled, the world (trains, economy, derailments) freezes while you are in any editing mode (Rails, Add, Stations, Sensors, Semaphores, Speed Signals, Forks, Trains, console or program editor), track construction becomes instantaneous, and every edit is journaled for deterministic undo and scenario export. Simulation only runs in play/view modes (Drive, Menu, Link/Unlink) or when the toggle is off.

### Construction (Rails Mode)
- **Shift + Arrows (or H, J, K, L)**: Build new tracks.
- **`a`**: Enter **Add Mode** to place infrastructure: `n` **Station**, `e` **Sensor**, `s` **Semaphore**, `g` **Speed Signal**.
- **Numbers (0-9)**: Set a step multiplier for cursor movement; press **Spacebar** to reset it to 1.

### Planning (2D and 3D)

Open **B:Planning** in the mode menu or press **`b`** on the map (in 3D, from **Rails** or **Menu**).
Use **↑/↓** or **`j`/`k`** to select a row in the works list or the company table.

1. Choose **Add** (`A`). Move the cursor with the arrow keys or `h/j/k/l` and press **Enter** at the start (A), then again at the destination (B). In 3D you can also click the map. Pick two different cells on flat ground or industry. If an endpoint is invalid, you can retry it without leaving the 3D preview.
2. Once the route appears, use `[` and `]` to compare routing policies. In 3D you can also use **PgUp/PgDn**. **Space** switches the view between A and B. The 3D preview shows an orange route with amber endpoints.
3. Press **Enter** to save the draft or **Esc** to discard changes. In 3D both actions return you to the list. In 2D you return to the map and can reopen the list with `b`. While planning in 2D, **Tab** toggles the status line.
4. Choose **Quotes** (`Q`) to select a company, then **Run** (`R`) to start construction. You can save a draft with an occupied-track warning, but you must clear the obstruction or change the route before starting.

**Edit** (`E`) opens the selected draft with A and B fixed. Saving a new policy clears the previous quote. Choose another quote before running the work. To change either endpoint, add a new route. **Add** and **Edit** are unavailable while any work is **Working** or **Paused**.

#### Managing planned works

- **`Q`**: Compare construction companies for the selected route and choose one. Companies that cannot build the route's bridges or tunnels are unavailable. Before choosing a company the row shows no cost or construction time; after choosing one it shows the company, quality, quoted cost and quoted time.
- **`D`**: Delete the selected draft.
- **`Run` / `R`**: Start the selected work with its chosen company. It checks cash, prepays the quote, and builds with the company time factor. Without a quote or enough cash it does not start.
- **`Pause` / `P`**: Stop the active work without cancelling it. Progress and prepaid cash are kept, the row becomes **Paused**, and the game can be saved.
- **`Resume` / `S`**: Continue a **Paused** work from the exact cell and tick where it stopped, without charging the quote again.
- **`Cancel work` / `X` / `Alt+X`**: While a work is **Working** or **Paused**, select its row and use this action. It asks for confirmation before cancelling; built track remains and the unused budget is refunded minus the penalty.
- **`Esc`**: Close the Planning list. Outside route preview, `Esc` on the map opens the File menu without cancelling an automatic work.
- The total line only sums works that already have a company quote; unquoted works stay blank.
- The same list actions are available as **Alt+A**, **Alt+E**, **Alt+Q**, **Alt+R**, **Alt+X**, **Alt+D** and **Alt+C**.
- The catalogue is provisional: `CHAPUCERT` and `RAPIDEX` are low quality and cannot build bridges/tunnels; `ARTESANA` and `IMPERIAL` are high quality and can. Quality is only a commercial promise until maintenance exists.
- During an automatic work the old plan points are hidden so the real rails become visible; when it finishes the row becomes **Done**, when paused **Paused**, and when cancelled **Cancelled**.
- Stored drafts stay painted on the map until they are built or deleted.
- Saving a draft also creates the marks `Way-<id>-start` and `Way-<id>-end` at its endpoints (for example, `Way-1-start` and `Way-1-end`). These marks remain if the row is deleted; a dedicated marks menu will come later.
- The list lives in the model and is saved with the game. An active **Working** work still blocks saving; use **Pause** first. A paused work is saved with its progress and can be resumed after loading.

### Moving Track Elements
In the **Stations** (`n`), **Sensors** (`e`), **Semaphores** (`s`) and **Speed Signals** (`g`) modes you can slide the selected element along the rail, in the direction the element itself is facing:
- **Shift + Up / Shift + k**: move the element one slot forward along the track.
- **Shift + Down / Shift + j**: move the element one slot backward.

The element follows the rail and crosses forks (using their active branch), skips positions occupied by other elements, never jumps over a train, and stops at the end of the line. Use the **Spacebar** to invert the facing direction of the selected element (in **Stations** mode, Spacebar inverts the station when no train is stopped on it; otherwise it starts the load/unload action). If a load/unload station is moved away from its loading zone and loses its influence, it becomes a generic station; an itinerary that asks that station to load or unload will then be passed through.

### Trains and Driving (Drive / Trains Mode)
- **Trains Mode**: Lowercase letters create wagons (keys 1, 2, 3 for cargo type). Uppercase letters create locomotives (keys 0-9 for color). Press **Enter** to finish.
- **Drive Mode**: Left/Right arrows select a train; if none was selected when you entered, the first available train is selected for you. Up/Down arrows accelerate/brake. **Spacebar** reverses direction (only when stopped).
- **Link / Unlink Mode**: Up/Down selects the end of the train. Left/Right selects the amount of wagons. **Spacebar** executes coupling/uncoupling.


### Command Line Interface (CLI) Mode
Press the `:` key to open the integrated console (similar to Vim). From here you can type direct commands to build tracks, spawn trains, or manipulate entities instantly.
Some useful commands:
- `go 10, 5;` - Move the cursor to an absolute coordinate.
- `new st;` - Build a station under the cursor.
- `new loco A red;` - Spawn a red locomotive 'A'.
- `train 1 set engine on;` - Start train 1's engine.
- `ls st;` - List all stations.
- `quit;` or `q` - Exit the game.

For a complete reference of the CLI commands, see **[grammar.md](grammar.md)**.

### Scenario Editor and Undo/Redo
- **`p`**: Open the **LeTrain Editor** (scenario editor). It has three tabs — **Scenario**
  (`seed` + `on build` + `on start`), **Programming** (the automation script) and **Config** (game
  settings) — a per-tab quick reference, and a footer with `Export`/`Import` of `.ltr` scenario
  files, `Reload from game`, `Apply program`, `Rebuild world` and `Close`. Save/Load moved to the
  File menu (**Esc**). `Esc` closes the editor. See **[scenarios.md](scenarios.md)**.
- **Record/edit mode (`R`)**: while it is on, **`u`** undoes and **Ctrl+R** redoes edits (the same
  as `undo;` / `redo;`). Outside this mode, `u` is the **Unlink** mode.

### Interaction
- **Spacebar**: In Semaphores, Speed Signals, or Sensors mode, invert the direction of the device.
- **Key 'm'**: In Semaphores mode, change the state (green/red). In Speed Signals mode, toggle the type of signal (Max/Min). In Trains mode, start/stop the engine.
- **Enter**: Start loading/unloading cargo when stopping a train at a station.

## 🏭 Station Types and Cargo

In LeTrain, logistics are the key to the economy. The map generates natural resource points procedurally, and your job is to connect them:

- **Load Stations (`▲`)**: Built adjacent to producing zones (e.g., coal, gold, or ruby mines). They extract material into your trains.
- **Unload Stations (`▼`)**: Built next to consuming zones (e.g., cities or factories). Here you sell your cargo and earn profits.
- **Generic Stations (`◇`)**: Act as waypoints or exchange points, and can be manually assigned.

*(Visual note: When playing in the 2D Terminal, tracks are rendered using continuous ASCII characters, and dead ends are marked with yellow icons. Additionally, you will see a blinking underline on the train while it is loading or unloading cargo, which will become solid when completed).*

## 💰 Economy and Profits

You start with your account at zero. To earn money you must:
1. Build tracks from a producing zone to a consuming zone.
2. Build a train and its wagons (beware of fuel costs!).
3. Transport the cargo. **Profit is calculated based on the distance traveled**: the longer the journey from the producing zone to the consuming zone, the higher the payout!

You can adjust the base costs and rewards by modifying the `letrain.cfg` file. It ships next to the
game; a `letrain.cfg` in the working directory overrides the packaged one. Besides costs, the file
holds other settings, such as `ui.highlightBlockedTracks=true` (the default), which tints
reserved/blocked tracks with the owning train's livery in both clients; set it to `false` to keep
the normal rail colour.

## 🕐 Game Time & Day/Night

The world runs on a logical game clock, independent from real time. The HUD shows the current game date and time (`D1 08:00`) in both the 2D terminal and the 3D view; a new game starts on **day 1 at 08:00** by default, and the **Game** tab of the New Game dialog lets you choose another **Start day** (1..366) and **Start time** (`HH:MM`) when the world is created. One full game day lasts 24 real minutes by default (adjustable in `letrain.cfg`). The clock is deterministic and drives the simulation, so the same scenario always replays with the same times.

- **Day/Night cycle**: Sunrise and sunset are simulated, and the world palette shifts through day, dusk and night in both clients: ambient light, sunlight, sky and terrain colours in 3D, and the terminal colour palette in 2D. The same network looks very different at midnight.
- **Headlights**: Locomotive headlights only shine once it gets dark, and only while the engine is running — switching the engine off turns them off. The two lamps stay visible (unlit) at any hour, and only the head locomotive of a consist shines: the other locomotives keep their lamps off.
- **Clock commands** (full syntax in **[grammar.md](grammar.md)**):
  - `time;` - Show the current game date and time.
  - `time set HH[:MM];` - Jump the clock, e.g. `time set 21:30;` or `time set 9;` for 09:00. Out-of-range times are rejected with a warning and the clock does not move.
- **Itinerary schedules use this clock**: The `arrival` and `departure` times of a waypoint are measured against the game clock, so `time set` is the quick way to test a timetable without waiting for the day to pass. See **Autopilot and Routes** below, **[grammar.md](grammar.md)** and **[scenarios.md](scenarios.md)**.
- **Time triggers (`at` / `every`)**: the program can automate actions by the game clock, not only by events: `at 6:30 { semaphore 1 open; }` opens the line every morning and `every 30m { … }` repeats a block on a fixed grid (with an optional `from` anchor). They use the same action block as event triggers, so train actions need an explicit reference (`train 5 …` or `train at station "Mine" load;`). Limits (64 active) and duplicates warn visibly, and a rejected action warns when it fires and is ignored. Loading a savegame **never catches up lost hours**: an `at` time already passed waits for the next day and `every` resumes at its next grid point. The editing pause freezes the clock, so fires do not accumulate. Full syntax in **[grammar.md](grammar.md)** §4.

## 🤖 Autopilot and Routes

To manage dozens of trains without going crazy, LeTrain includes an Autopilot that you can program yourself. Check the complete programming guide at: **[grammar.md](grammar.md)**.

Itineraries also support **timetables and shunting maneuvers**: each waypoint can carry an `arrival` and/or `departure` time (24 h clock). On arrival the waypoint actions run, the train **holds until its departure** and then leaves; if the actions finish late, it leaves late and the delay is recorded. A repeating daily service can end with `park` (brakes, engine off, autopilot still armed) and start again by itself on its next scheduled departure. Punctuality is reported per stop in `info train N`: arrival/departure deviation in game minutes, plus current, average and maximum deviation. The selected train's status line in the HUD shows the current deviation as a compact signed value (`Punct: +2`, `+` late / `−` early); until a scheduled stop is measured it shows nothing. Waypoints can chain maneuvers as well, including `uncouple`/`couple … all` and `stop on contact`, for run-arounds and siding moves. See the **Autopilot and Itineraries** section of **[grammar.md](grammar.md)** and the scenario guide **[scenarios.md](scenarios.md)** for the full syntax and examples.

---
<div align="center" style="margin-top: 40px; margin-bottom: 40px;">
  <img src="https://img.shields.io/badge/Java-17%2B-ED8B00?style=flat-square&logo=openjdk&logoColor=white" alt="Java 17+">
  <img src="https://img.shields.io/badge/LibGDX-Engine-E3363E?style=flat-square&logo=libgdx&logoColor=white" alt="LibGDX">
  <img src="https://img.shields.io/badge/Open_Source-%E2%9D%A4%EF%B8%8F-2EA44F?style=flat-square" alt="Open Source">
  <br><br>
  <strong>The Letter Train Simulator (LeTrain)</strong><br>
  Developed with ☕ by <a href="https://github.com/antoniovazquezaraujo">Antonio Vázquez Araújo</a><br><br>
  <a href="https://github.com/antoniovazquezaraujo/LeTrain/issues">Report a Bug</a> &nbsp;|&nbsp; 
  <a href="https://github.com/antoniovazquezaraujo/LeTrain">Source Code</a> &nbsp;|&nbsp; 
  <a href="mailto:antoniovazquezaraujo@gmail.com">Contact (Email)</a>
</div>
