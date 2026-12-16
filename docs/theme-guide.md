# Designing a theme

This guide is for people who design dashboards. You need a computer with a browser; you do not need to write code. How to install the launcher and open a finished file in the car is in the [user guide](guide.md).

The Studio draws with the same engine as the launcher, so what you see is what the car shows. **It has not been compared on a real head unit yet** ([what has been tried](reports/alpha.md)).

Contents: [First theme with a module of its own](#1-a-first-theme-with-a-module-of-its-own) · [Layout](#2-layout) · [Colours and text](#3-colours-and-text) · [Modules](#4-modules) · [Data, rules and formulas](#5-data-rules-and-formulas) · [Movement](#6-movement) · [Screens](#7-screens) · [Pictures and fonts](#8-pictures-and-fonts) · [Before you pass it on](#9-before-you-pass-it-on) · [Keys](#10-keys)

## 1. A first theme with a module of its own

This takes you once through everything: a page, a module "Fuel" that turns red when the tank is nearly empty, and a file for the car.

Start the Studio ([how](guide.md#3-make-your-own-dashboard)) and click **Start with an empty page**. You get colours, text styles, modules and the bar at the bottom from the theme Minimal Black, but nothing on the first page yet.

**The window.** On the left is what you can add, in the middle the dashboard, on the right the settings of what is selected. With nothing selected, the right side shows the page and what the whole theme shares. At the top you choose the screen, the colours and the invented data of the preview.

![The Studio with a card for the fuel level, and numbers on the buttons this guide talks about](images/studio.png)

Some buttons only have a picture. Their names appear when the pointer rests on them:

1. **Set values by hand**: how the theme looks with a value of your choice
2. **Compare**: this page on every screen, or in every palette
3. **Problems and hints**
4. **Choose data** beside a property
5. **Make it a setting of the module** (the sliders, only inside a module)

### Build the card

1. On the left, open **Elements** and click **Container**. A card appears in the middle and is selected.
2. On the right, under **Content**, set **Arranged** to **In a column** and **Gap** to 16.
3. Click **Text** on the left. While a container is selected, a click puts things into it. On the right, type `Fuel` into **Says**.
4. Click **Text** again. Beside **Says**, click the button for data, type `fuel` and choose **Fuel level**. The field now holds a formula in double braces, and the card shows a number. Type a space and `%` behind the braces. Choose the **Style** "headline".
5. Click **Level** on the left. Beside **Value, 0 to 1**, click the button for data and choose **Fuel level** again. Now the bar shows the fuel.

In the bar's name, "0 to 1" means from empty to full. Data that is measured otherwise, such as the speed, is brought to that range with a formula; the Studio writes it for you, and you can change the limits.

### Let it warn

6. The bar is still selected. On the right, open **Rules**, click **Add a rule** and choose **Fuel below 12 %**. Under "then", click the colour beside **Filled part** and choose **crit**.
7. Try it: click **Set values by hand** at the top, then **Fuel level**, and type 8. The bar turns red. Click the cross beside the value to go back to the invented one.
8. Unknown is not the same as empty. Choose **No data** at the top, in place of the invented drive: the text says "—", but the bar looks like an empty tank. With the bar selected, open **Visibility**, click **Only when …** and choose **Fuel level**. It now says "is known", and the bar disappears. Choose the drive in the city again.

### Make it a module

9. Click the card beside its content, so that the whole card is selected (the heading on the right says "container"), and press **Ctrl+Alt+K**. Call it `Fuel card`, choose **Belongs to: Car** and click **Save**.

The card on the page is now a use of the module, and the module stands in the list under **Modules**. In the car, people can choose it for every place of the dashboard.

10. Click **Edit the module itself** on the right. Double-click the card to get to what it holds, and click the word "Fuel". Click the sliders beside **Says**, call the setting `Caption` and click **Make it a setting**. Click **Back to the dashboard**.
11. The card is still selected, and under **Module** it now has a field **Caption**. Every use can have its own.

### Put it into a place

A place is the part of a theme that people can fill differently in the car. Whatever you put on a page directly stays as you made it.

12. Press Delete: the card leaves the page, but the module stays in the list.
13. From **Elements**, drag **Place for a module** to the left part of the dashboard. On the right, under **Module**, choose **Fuel card** beside **Shows**.
14. Click **Compare** above the dashboard. You see the page on every common screen. The place holds on to the edge that was nearest when you dropped it, so it stays at the left everywhere. Click **Compare** again to go back.

### Take it to the car

15. Press **Try it** at the top: now the dashboard behaves as in the car. Press it again to go on editing.
16. With nothing selected, open **About the theme** on the right and give it a name.
17. The button at the top right says **No problems**, or what is wrong. Click it to see the hints as well.
18. Click **Export**, and open the file on the device: Settings → Themes → **Open a theme file**.

## 2. Layout

**Positions hold on to edges.** Under **Position and size** you choose what a thing keeps its distance to: the left edge, the centre, the right edge, or both edges, in which case it grows with the screen. What you drop from the list holds on to what is nearest; dragging it later keeps that choice. Choose the edge that matters on other screens too: a clock at the right stays at the right.

**Containers arrange.** "Freely" leaves everything where you put it. In a row, column or grid the container does the spacing, and things move up when something is hidden.

- Double-click goes inside a container, Escape back out.
- Drop something on a container to put it in, and beside it to take it out.
- **Ctrl+G** puts what is selected into a new container.
- Under **Layers** you see everything in order, and can lock or hide things for editing.

**Sizes.** "Fits content" makes a thing as large as what is in it. Give texts with changing content a fixed width, so that nothing jumps when a song has a long title.

**Pages.** Under **Pages** you add pages, from a layout or empty. A page can be reached when something opens it: select a button and choose **Open a page** under **When pressed**. With the arrows switched on, a swipe leads to it as well. What stands on every page, such as the bar at the bottom, belongs to all of them and is changed once.

**A theme must lead to the list of apps and to the settings.** Otherwise the launcher refuses it, because people could not get out again. The bar at the bottom of the templates does this already. If you build your own, give one button the action **Show all apps** and another **Open settings**.

## 3. Colours and text

Colours, text styles, sizes and speeds have names. Everything that uses a name changes with it. Use names instead of single colours: only then do palettes work.

**Palettes** are sets of colours for the same names, such as one for the day and one for the night. People choose them in the car.

- **Basic colours** are what every palette starts from. "Only ‘Sand’" above the list of colours means that a change applies to that palette alone.
- Under **Palettes** you add, rename and delete them. An empty page starts with the two palettes of Minimal Black; make them yours or delete them.
- Beside each name you say whether the palette is **Dark** or **Light**. Texts without a colour of their own follow it, and a choice for the user can have other colours for each.
- **By day** and **At night** name the palettes that follow each other when people choose "Day and night" in the car.

**Choices for the user** are questions such as "Accent: blue or orange". Each answer can replace colours and sizes.

**Text styles** hold font, size, weight and spacing. Use few: one for large values, one for names, one for small print.

**The launcher's own pages,** such as the menu and the settings, take over your colours, so that they look like part of your theme. They need these names:

| Name | Used for | Contrast needed |
|---|---|---|
| `ground` | behind everything | |
| `surface` | cards and fields | |
| `ink` | text | 4 to 1 on `ground` and on `surface` |
| `dim` | text of less weight | 2.5 to 1 on `ground` and on `surface` |
| `accent` | what is chosen | |
| `onAccent` | text on `accent` | 3 to 1 on `accent` |
| `line`, `edge`, `warn`, `crit`, `info` | lines, edges, warnings. If one is missing, the launcher uses its own | |

If a name of the first six is missing, hard to read or transparent in the palette in use, these pages stay black and white. The Studio tells you so in its hints. They keep their own font and structure in every theme, so that people can always find their way back.

## 4. Modules

A module is a part of the dashboard that can be used several times and that people can choose in the car.

| You want to | How |
|---|---|
| make one from what is there | Select it and press Ctrl+Alt+K |
| make one from nothing | **Modules** → **New module**. The dotted frame shows its size |
| change the original | Double-click a use, or **Edit the module itself**. If it is not used anywhere: the three dots on its card → **Edit** |
| get to what is in it | Double-click once more. Under **Layers**, "The whole module" is the container that holds everything |
| let uses differ | Click the sliders beside a property, or add a setting under **Settings of this module** |
| change several uses at once | Select them with Shift; what they have in common stands on the right |
| turn a use back into single things | Ctrl+Alt+B |
| use modules from another theme | **Modules** → the three dots → **Take modules from a file** |
| pass modules on | The same menu → **Save modules as a file** |

**A module or a part?** A module is offered in the car. A part, such as a button you use ten times, is only offered to you, under **Elements**.

**Make it stretch.** A place can be larger or smaller than the module was drawn. Open the module, select things and let them hold on to both edges or the centre. **Usual size** is the size it starts with; a module whose container fits its content is as high as that content. **At least** is the smallest size at which it still looks right; the Studio tells you if a place is smaller.

**Settings** can be a text, number, colour, icon, choice, condition, formula or action. Give each a value to start with that looks good, because in the car people choose a module but cannot fill in its settings. A module without sensible starting values shows up empty there.

A setting can also be a limit. Say your module shows the engine's temperature, and each use decides from when it is too hot: add a setting "Too hot from" of the kind **Number**, starting with 110. In a rule, choose the temperature and **is at least**, click the sliders beside the number and choose the setting. In a formula, settings are called `props.` and their name, as in `vehicle.temperature.coolant >= props.too_hot_from`. The list of data offers them at its top.

**Module files** (`.odmodule`) carry what the modules need: colours, text styles, fonts with the licences, icons and other parts. When you take modules into a theme that already has a colour of the same name, they use the colour of that theme and so fit in. The launcher cannot open such files; they are for the Studio.

## 5. Data, rules and formulas

### Data

Beside most properties is a button that offers data: time, music, weather, connections, apps and the car. In a text you can mix both: `Range {{ format(vehicle.range, 'distance') }}`.

**Never count on data being there.** Most cars give only a few values, and many people use the launcher without any car data. So:

- Look at every page with **Data in the preview** set to **No data**.
- For a text, **Without data** says what stands there instead. Usually that is "—".
- Hide what makes no sense without its value: **Visibility** → **Only when …** → the value → **is known**. In a formula: `available(vehicle.fuel.level)`.
- Never show 0 for a value that is unknown. A bar at 0 looks like an empty tank; hide it instead.

Values the car has not confirmed for a while are drawn pale, by the launcher and in every theme.

### Rules

A rule says: if this holds, that looks different. It can change colours, opacity, text, icon, size, turn and shift, but not the layout. Click **Add a rule** and choose one of the usual conditions, or **Something else …** for any other data. Several rules can belong to one thing. If several hold at once, the last one in the list wins, so put the most important one last.

### Formulas

Wherever data can stand, a formula can stand too. While you type, the Studio suggests names and shows the result below the field.

**Numbers are always in the same units,** whatever people choose in the car: speed in metres per second, distance in metres, temperature in °C, pressure in kilopascals, levels and shares from 0 to 1. The editor for conditions converts for you. In a formula, let `format` write the value, in the units people chose:

| Formula | Result |
|---|---|
| `format(vehicle.speed, 'speed')` and `unit(vehicle.speed)` | 72 and km/h, or 45 and mph |
| `mapRange(vehicle.speed, 0, 66.7, 0, 1)` | the speed as a level from 0 to 1, full at 240 km/h |
| `mapRange(vehicle.temperature.coolant, 40, 130, 0, 1)` | a temperature as a level, empty at 40 °C and full at 130 °C |
| `mapRange(vehicle.speed ?? 0, 0, 66.7, -130, 130)` | the angle of a needle. `??` means "or, if there is none": here the needle rests at its start. Then hide the needle, or show "—" beside it, so that nobody reads it as 0 |
| `vehicle.speed > 13.9 ? 'fast' : 'slow'` | one or the other; 13.9 m/s are 50 km/h |
| `hour(system.time) >= 22 \|\| hour(system.time) < 6` | true at night |

**Functions** below the field lists all of them with examples. All names are in the [list of data](../spec/format/data-keys.md), all rules in the chapter on [formulas](../spec/format/expressions.md).

### States

A state is something the dashboard remembers while it runs, for example whether a drawer is open. Add it under **States**, change it with the action **Switch a state**, and use it in conditions as `state.name`.

## 6. Movement

Under **Motion**, choose what changes gradually and how fast, and how a thing appears. Speeds have names as well (**Speeds of movement**). How one page follows another is set in **Layers**: under "On every page", select "Where pages appear".

- Colours, opacity, levels, turns, sizes and shifts can move. Boxes and texts cannot.
- Keep it short: 100 to 300 milliseconds. Needles may take longer.
- Nothing should move all the time. It draws the eye away from the road and costs an old head unit its speed.
- People can switch movement off in the car. Then everything changes at once, so no information may depend on it.

## 7. Screens

There are three kinds: **Ultrawide** (more than twice as wide as high), **Wide**, and **Upright**. Within one kind the theme is scaled.

1. Look at your page with **Compare** above the canvas. It shows all common sizes next to each other.
2. If something only needs another place or size on one kind, choose **Only Ultrawide** (or the kind you work on) above the canvas, and change it. A dot marks what differs; a click on it makes it the same again. For a single thing, **A place of its own on Ultrawide screens** under **Position and size** does the same.
3. To leave something out on one kind, choose **Only Ultrawide**, select it and press Delete. It stays on the others.
4. If the page has to be arranged quite differently, select nothing and tick **A layout of its own on Ultrawide screens** on the right. From then on, the two are changed separately, also when you add something.
5. Choose **All screens** again before you go on.

Under **Screens**, with nothing selected, you decide which kinds the theme supports. A screen of another kind shows the closest layout with black edges.

To design for one device exactly, import its description: in the launcher, Settings → Diagnostics → **Save a description of this device**.

## 8. Pictures and fonts

Add files under **Assets**, or drop them onto the window.

- **Icons** are SVG drawings in one colour; the colour comes from the theme. After adding one, the Studio says what it left out. If something is missing, turn texts and lines into paths in your drawing program. Gradients, filters and embedded pictures do not work.
- **Images** are PNG or JPEG. Save them no larger than they are shown. Themes above 8 MB get a hint.
- **Fonts** can be TTF, OTF or WOFF. WOFF2 cannot be read; take another file of the same font.

**Check the licence.** A theme you pass on passes on its fonts and pictures too. Fonts under the SIL Open Font License or the Apache License may go along, if their licence text does. Add it under **Assets** → **Licences**, as a text file.

Do not use the logos of car makers.

## 9. Before you pass it on

**Errors and hints.** The button at the top right shows both. The launcher refuses a theme with errors. Hints do no harm, but each one is something a driver would notice:

| Hint | What to do |
|---|---|
| Too small to hit | At least 9 mm in both directions. Make the container with the action larger, not the icon |
| Text too small | At least 2.5 mm high on the screen |
| Contrast too low | At least 4.5 to 1 for text, 3 to 1 for large text. Check every palette |
| Cut off, beyond the edge, on top of something, a place too small for its module | Click the hint; it goes to the screen where it happens and selects what has to move |
| Black edges | Add a layout for that kind of screen |
| The menu stays black and white | See [the launcher's own pages](#3-colours-and-text) |
| Files not used | Click **Remove unused files** beside the hints. Undo brings them back |

Sizes in millimetres are estimates from usual screens, unless you imported a description of your device.

**Look at it yourself:**

- every page with "No data";
- every palette, with **Compare** → **Palettes**;
- every kind of screen;
- in another language, if you have translated it;
- with **Try it**: does every button do something, and is there a way back from every page?

**A dashboard is read at a glance.** One large value is better than six small ones. Whatever nobody needs while driving belongs on a page of its own.

**Other languages.** Write the theme in one language. Translations are files in the theme's folder `strings/`, such as `strings/de.json`:

```json
{ "Outside": "Außen", "Fuel card": "Tankkarte", "Walnut": "Nussbaum" }
```

Left is the text as it stands in the theme. This also covers the names of palettes, choices, modules and places, which the launcher shows in its settings. The Studio keeps these files and shows them in the preview (the three dots at the top → **Language**), but cannot write them yet. For that, take the exported file apart with the [command-line tool](../README.md#building), add the translations, and put it together again:

```
odtheme unpack my-theme.odtheme my-theme
odtheme pack my-theme my-theme.odtheme
```

**Versions.** Raise the **Version** under **About the theme** when you pass on a change. A file with the same id replaces the older one on the device, and people keep their apps and settings.

**Your own apps.** If you have chosen apps for shortcuts, the Studio asks on export who the file is for. Choose the answer for others when you pass it on; then your apps stay out of it.

## 10. Keys

| Key | |
|---|---|
| Arrows, with Shift | Move by 1, by 10 |
| Ctrl+Z, Ctrl+Shift+Z | Undo, redo |
| Ctrl+C, Ctrl+V, Ctrl+D | Copy, paste, duplicate |
| Ctrl+G, Ctrl+Shift+G | Put into a container, take the container away |
| Ctrl+Alt+K, Ctrl+Alt+B | Save as a module, turn a use into single things |
| Enter, Escape | Go inside, back out |
| Tab | The next thing beside it |
| `[`, `]` | Further back, further to the front |
| Shift+1 | Show the whole dashboard |
| Ctrl+S | Export |

On a Mac, Cmd takes the place of Ctrl.

## Learning from the examples

The three themes on the start page can be opened and taken apart:

- **Minimal Black** — few elements, large type, lists and folders, settings for modules.
- **Night Flight** — gradients, rings, levels and a glow, made without a single picture.
- **Classic Dials** — needles driven by formulas, a clock with hands, drawn metal, a tuner with its own rules.

Those who want to write themes by hand find everything in the [specification](../spec/README.md).
