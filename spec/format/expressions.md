# Expressions

Draft for format version 1. Design: [architecture 5.4](../../docs/blueprint/01-architecture.md). Code: `engine/src/commonMain/kotlin/org/opendashboard/engine/expr/`.

A theme never contains code. Where a value depends on data, it contains an expression in the small language described here. The language has no loops, no assignments and no way to define functions, so an expression always ends and cannot change anything.

## 1. Where expressions appear

- **In texts**, between `{{` and `}}`: `"{{ format(vehicle.speed, 'speed') }} {{ unit(vehicle.speed) }}"`. A text may contain several.
- **As conditions**, without braces: `visibleWhen`, the `if` of a rule, the `where` of a list.

An expression has at most 512 characters and at most 32 levels of nesting.

## 2. Values

| Kind | Meaning |
|---|---|
| number | A 64-bit floating point number |
| text | A string of characters |
| boolean | `true` or `false` |
| time | A moment, as local wall-clock time. It has no text of its own; `format()` writes it |
| list | A row of items, for example the active warnings |
| item | One entry of a list, with named fields |
| none | No value |

Every value has a **status**. In order from best to worst: `ok`, `stale`, `loading`, `unavailable`, `unsupported`, `denied`, `error`. Only `ok` and `stale` come with a value; all others are "no value" with a reason. A result takes the worst status of the values it was computed from, so a speed computed from a stale reading is stale.

## 3. Syntax

**Numbers**: `12`, `0.5`. Digits with an optional fraction, at most 15 significant digits. No exponent, no sign; `-` is an operator.

**Texts**: in single or double quotes, `'km'` or `"km"`. The only escapes are the quote in use and the backslash: `'it\'s'`, `'a\\b'`.

**Booleans**: `true`, `false`.

**Names**: data keys such as `vehicle.speed`, component properties `props.label`, state of the theme `state.open`, the item of a list `item.label`, and the flags `pressed` and `disabled`. A name consists of segments joined by dots; a segment starts with a letter or underscore and continues with letters, digits and underscores.

**Operators**, from the loosest binding to the tightest:

| Level | Operators | Note |
|---|---|---|
| 1 | `c ? a : b` | |
| 2 | <code>&#124;&#124;</code> | |
| 3 | `&&` | |
| 4 | `==` `!=` | |
| 5 | `<` `<=` `>` `>=` | Does not chain: `a < b < c` is refused |
| 6 | `??` | `a ?? b` is `a` if it has a value, otherwise `b` |
| 7 | `+` `-` | |
| 8 | `*` `/` | |
| 9 | `!` `-` | In front of a value |
| 10 | `f(x)`, `.field`, `( )` | A field follows a call or a bracket: `first(vehicle.warnings).text` |

## 4. Evaluation

1. **No value in, no value out.** An operator or function that receives "no value" gives "no value" with the same status. The exceptions are the ones made for this case: `??`, `available()`, `status()`, and `&&` and `||` when their left side already decides the answer.
2. **No silent conversion.** A value of the wrong kind gives "no value" with the status `error`. `+` adds numbers only; texts are joined by writing them next to each other in a text with `{{ }}`.
3. **Never infinite.** A division by zero, or any result that is not a finite number, gives "no value" with the status `error`.
4. `==` and `!=` compare two numbers, two booleans, two times or two texts. `<`, `<=`, `>`, `>=` compare two numbers or two times.
5. `&&` and `||` take booleans. The right side is not evaluated when the left side decides.
6. **A condition without a value counts as false.** A warning bound to a key nobody provides stays hidden.
7. **In a text**, each `{{ }}` is replaced by its value: a text as it is, a number with at most three decimals and without trailing zeros, a boolean as `true` or `false`. A time, a list or an item is an error there; it needs `format()`, `count()` or a field. **If one binding has no value, the whole text has none**: the node shows its fallback, not a sentence with a hole in it.

## 5. Functions

| Function | Result |
|---|---|
| `format(value, 'style')` | The value as text, in one of the styles of section 6. The style is a quoted name and is checked when the theme is loaded |
| `round(x)` | The nearest whole number. Halves go away from zero: `round(2.5)` is 3, `round(-2.5)` is -3 |
| `floor(x)`, `ceil(x)` | The next whole number down or up |
| `clamp(x, low, high)` | `x`, held between `low` and `high` |
| `min(a, b, …)`, `max(a, b, …)` | The smallest or largest of two or more numbers |
| `mapRange(x, fromLow, fromHigh, toLow, toHigh)` | `x` carried over from one range to another in a straight line. The result stays inside the target range. If `fromLow` equals `fromHigh` the result is `toLow` |
| `upper(text)`, `lower(text)` | The text in capital or small letters (section 7) |
| `available(name)` | `true` if the name has a value right now |
| `status(name)` | The status of the name as text, for example `'stale'` |
| `unit(name)` | The unit the user reads this value in: `km/h` or `mph`, `km` or `mi`, `°C` or `°F`, `%`, `rpm`, `bar` or `psi`. Empty for values without a unit |
| `hour(time)`, `minute(time)` | The whole hour from 0 to 23 and the whole minute from 0 to 59, for the hands of a clock: `rotate` of `{{ hour(system.time) * 30 + minute(system.time) / 2 }}` |
| `count(list)` | The number of items |
| `first(list)` | The first item. An empty list gives "no value" with the status `unavailable` |
| `contains(text, part)` | `true` if `part` occurs in `text`, without regard to capitals (section 7). An empty `part` is contained in everything |
| `app('place')` | The app the user put into this place, as an item with `label`, `package` and `icon`: `app('home.1').label`. No value while the place is empty. The name is a fixed text, so that the launcher can list all places of a theme |

`available`, `status` and `unit` ask about a name itself and therefore take a name, not a computed value.

## 6. Format styles

Data arrives in fixed units, whatever the user prefers to read: speed in metres per second, distance in metres, temperature in degrees Celsius, shares as a fraction from 0 to 1, pressures in kilopascals, durations in seconds. A time is local wall-clock time in milliseconds since 1 January 1970, 00:00; the launcher applies the time zone before the engine sees it. The style converts to the user's units. A theme therefore never contains "km/h" or a conversion factor.

| Style | Takes | Writes | Example |
|---|---|---|---|
| `time` | time | Hours and minutes. With the 12-hour clock the hour has no leading zero | `09:05`, `9:05` |
| `period` | time | `AM` or `PM` with the 12-hour clock; an empty text with the 24-hour clock | `PM` |
| `weekday` | time | The name of the day | `Tuesday` |
| `weekday-short` | time | Its first three letters | `Tue` |
| `day-month` | time | Day and month | `15 December` |
| `date` | time | Day, month and year | `15 December 2026` |
| `speed` | number | Whole kilometres or miles per hour | 27.78 gives `100` or `62` |
| `distance` | number | Whole kilometres or miles | 420000 gives `420` or `261` |
| `temperature` | number | Whole degrees Celsius or Fahrenheit | 21.4 gives `21` or `71` |
| `temperature-fine` | number | Degrees Celsius with one decimal, or whole degrees Fahrenheit: for a temperature somebody sets | 21.5 gives `21.5` or `71` |
| `percent` | number | Whole percent, without the sign | 0.42 gives `42` |
| `pressure` | number | Bar with one decimal, or whole psi where distances are in miles | 240 gives `2.4` or `35` |
| `duration` | number | `m:ss`, from one hour on `h:mm:ss`. Negative values and 100 hours or more are an error | 225 gives `3:45` |
| `0`, `0.0`, `0.00`, `0.000` | number | The number with that many decimals | `0.0` of 3.14159 gives `3.1` |

Rounding is always half away from zero. Numbers beyond ±2<sup>53</sup> are not written and give an error. Years from 1 to 9999 are valid. Month and weekday names are English or German, following the launcher's language.

The engine writes numbers and dates itself and uses no platform function for it, because the launcher on Android 4 and the Studio in a browser must produce the same characters.

## 7. Capital and small letters

`upper()`, `lower()` and the text style's case setting use a table inside the engine: basic Latin, Latin-1, Latin Extended-A, Greek and Cyrillic. `ß` becomes `SS` in capitals. Characters outside these ranges stay as they are. Platform functions are not used, because their result depends on the device's language and Unicode version.

## 8. Checks when a theme is loaded

Every expression is read once when the theme is loaded. A fault is reported with file, line and column, and one of these codes:

| Code | Meaning |
|---|---|
| `expr.empty` | Nothing between the braces, or an empty condition |
| `expr.syntax` | Not a valid expression |
| `expr.tooLong` | More than 512 characters |
| `expr.tooDeep` | More than 32 levels of nesting |
| `expr.unknownFunction` | A function that does not exist |
| `expr.arguments` | Too few or too many arguments, or a computed value where a name is needed |
| `expr.unknownStyle` | `format()` with a style that does not exist |
| `expr.app` | `app()` without a fixed name |
| `expr.kind` | A value of a kind that can never work there, for example a text given to `round()` |

`expr.kind` is only reported where the fault is certain from the theme alone. What depends on live data is handled by rule 2 of section 4 while running.

## 9. Decided while building

These rules are not in the blueprint. They are stated above as if settled; they are listed here so they can be reviewed.

1. `??` binds tighter than comparisons, so `vehicle.speed ?? 0 > 10` compares the result of `??`.
2. Rounding is half away from zero everywhere.
3. A number in a text gets at most three decimals, without trailing zeros.
4. The list of format styles in section 6 and the fixed units data arrives in.
5. A time is local wall-clock time; the engine knows no time zones.
6. Month and weekday names in English and German only.
7. The engine's own case table and its extent.
8. `+` does not join texts.
9. One missing binding makes the whole text missing.
10. `a < b < c` is refused instead of being read left to right.
