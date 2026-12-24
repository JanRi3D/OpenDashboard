# The theme format

A theme is a text file in JSON with the ending `.odtheme`. It holds colours, an arrangement and what stands where. It is
only data: it cannot start anything, read anything or go online. Everything but the first two lines can be left out; what
is missing comes from the built-in theme "Horizon".

```json
{
  "odtheme": 1,
  "name": "Sunset",
  "version": 1,
  "layout": "large",
  "accent": "mint",
  "skies": {
    "day": {
      "sky": "#F2D7C2", "ground": "#FBF3EC", "text": "#2B1A12", "muted": "#5F4638",
      "tile": "#FFFDFB", "edge": "#E0C3AE", "line": "#E9D3C3", "tick": "#6B2B1A12", "light": true
    }
  },
  "accents": { "mint": { "top": "#96EBD7", "low": "#51C9AC", "ink": "#0D211C" } },
  "places": { "b": "WEATHER", "go": "auto", "p0": "MAPS", "p1": "MUSIC" }
}
```

| Field | Meaning |
| --- | --- |
| `odtheme` | Always 1 |
| `name` | Up to 40 characters. A theme with the same name is replaced. |
| `version` | A number from 1 on, shown under the name |
| `made` | `"studio"` if it comes from the Studio in the browser. Optional. |
| `layout` | Arrangement on wide screens: `all`, `large`, `scale` or `round` |
| `accent` | Colour of the main button: `amber`, `mint` or `blue` |
| `skies` | Colours for `dawn`, `day`, `dusk` and `night` |
| `accents` | Own colours for `amber`, `mint` and `blue`: `top` and `low` of the button, and `ink` for what is written on it |
| `places` | What stands where |

Colours are `#RRGGBB`, or `#AARRGGBB` with transparency. The profile can choose another arrangement, another accent and
other apps at any time; the theme only says how it begins.

## The colours of a sky

| Name | Where |
| --- | --- |
| `sky` | Behind the clock and the speed |
| `ground` | Everything else, and the bar |
| `text`, `muted` | Main text, and what stands below it |
| `tile`, `edge` | Buttons and tiles, and their border |
| `line` | Lines between things |
| `tick` | Marks of the scale that the speed has not reached. Without it: the text colour, half transparent |
| `light` | Whether it is a bright sky. Decides which colours the signs of the apps get. Without it: from the brightness of `ground` |

## Places

| Key | Place | Values |
| --- | --- | --- |
| `sky` | Large, on the left | `CLOCK_SPEED`, `SPEED`, `CLOCK`, `RANGE` |
| `go` | Main button | `auto` for Android Auto, `last` for the app that was used last, or a kind of app |
| `a` | Upper middle | `WEATHER`, `RANGE`, `TRIP`, `CLOCK`, `NOTHING` |
| `b`, `m` | The two tiles | `RANGE`, `WEATHER`, `DOORS`, `TRIP`, `TURN`, `RPM`, `NOTHING` |
| `e` | On the right | `MUSIC`, `WEATHER`, `TRIP`, `NOTHING` |
| `c` | Left in the bar | `TEMPERATURE`, `OUTSIDE`, `NOTHING` |
| `d` | Right in the bar | `TRIP`, `MUSIC`, `CLOCK`, `NOTHING` |
| `p0` … `p4` | Apps in the bar | A kind of app |

Kinds of apps are `AUTO`, `SETTINGS`, `MAPS`, `RADIO`, `PHONE`, `DASHCAM`, `MUSIC`, `PODCASTS`, `AUDIOBOOKS`,
`BLUETOOTH`, `BROWSER`, `EQUALISER`, `FILES`, `BUTTONS` and `VIDEO`. Each radio puts its own app of that kind there.

## What is checked

A theme is refused if its file is larger than 512 KB, if a colour cannot be read, or if the contrast is below 4.5 to 1:
`text` on `sky` and on `ground`, `ink` on `top` and on `low`. Nobody should have to guess at the speed.
