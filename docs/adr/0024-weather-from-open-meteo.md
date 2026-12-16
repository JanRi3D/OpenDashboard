# 0024 — Weather comes from Open-Meteo, and only if the user chooses a place

- Status: Provisional. Chosen while building, open for review
- Date: 2026-12-16
- Deviates from: [architecture, section 2](../blueprint/01-architecture.md), which asks for encrypted connections on every version

## Context

Weather is the first function that needs the internet. The launcher has no server of its own and should not need a key that could be read out of the app.

## Decision

- The service is [Open-Meteo](https://open-meteo.com). It needs no key and no account.
- Nothing is sent before the user enters a place. "No weather" ends it and deletes what was stored.
- The launcher sends the coordinates of the place, rounded to about a kilometre, every 30 minutes while it is on screen. It never asks for the device's position. A search sends the name that was typed.
- From Android 5 on, the connection is encrypted. Android 5 to 7.0 do not know the service's certificate authority, so two of its root certificates come with the app and are used for this service only.
- **Up to Android 4.4 the connection is not encrypted.** The service accepts only ciphers that Android has had since version 5. The weather page says so before a place is entered.
- The source is named wherever the weather is shown, as its licence (CC BY 4.0) asks. Themes get it as `weather.source`.
- Old values are marked as such after two hours and disappear after twelve.

## Alternatives considered

- **No weather up to Android 4.4:** the head unit this project is made for would go without. What somebody on the same network could read is a town and its weather.
- **An encryption library in the app:** several megabytes, and one more thing to keep up to date.
- **An own server in between:** costs, operation and responsibility for data.

## Consequences

- The free service is for non-commercial use, up to 10,000 requests a day. A launcher that is sold or shows advertisements needs a contract. With many users the number of requests has to be looked at again.
- Somebody on the same network as an old head unit can read the place and could send wrong weather. The answer is read as data with checked limits, so nothing else can be done with it.
- The app now has the permission to use the internet. Nothing but the weather uses it.
