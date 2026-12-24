package me.ri3d.dashboard.look

/**
 * The icons as SVG paths on a field of 24 by 24. Those above [WHEEL] are drawn with a line, the others are filled.
 */
object Icon {
    const val HOME = "M3 11.5 12 4l9 7.5M5.5 9.5V20h13V9.5M10 20v-6h4v6"
    const val BACK = "M19 12H5M12 19l-7-7 7-7"
    const val LEFT = "M15 5l-7 7 7 7"
    const val RIGHT = "M9 5l7 7-7 7"
    const val DOWN = "M5 9l7 7 7-7"
    const val ARROW = "M4 12h15M13 6l6 6-6 6"
    const val PLUS = "M12 4v16M4 12h16"
    const val MINUS = "M5 12h14"
    const val CHECK = "M4 12.5l5.5 5.5L20 7"
    const val CROSS = "M6 6l12 12M18 6 6 18"
    const val SEARCH = "M10.5 4a6.5 6.5 0 1 0 0 13 6.5 6.5 0 0 0 0-13zM15.5 15.5 21 21"
    const val GEAR =
        "M10.21 4.82L10.47 2.32L13.53 2.32L13.79 4.82L15.81 5.66L17.76 4.07L19.93 6.24L18.34 8.19L19.18 10.21L21.68 10.47L21.68 13.53L19.18 13.79L18.34 15.81L19.93 17.76L17.76 19.93L15.81 18.34L13.79 19.18L13.53 21.68L10.47 21.68L10.21 19.18L8.19 18.34L6.24 19.93L4.07 17.76L5.66 15.81L4.82 13.79L2.32 13.53L2.32 10.47L4.82 10.21L5.66 8.19L4.07 6.24L6.24 4.07L8.19 5.66zM12 8.7a3.3 3.3 0 1 0 0 6.6 3.3 3.3 0 0 0 0-6.6z"
    const val PERSON = "M12 3.5a4 4 0 1 0 0 8 4 4 0 0 0 0-8zM4 21a8 8 0 0 1 16 0"
    const val SLIDERS = "M4 7h9M17 7h3M4 17h3M11 17h9M15 4.5v5M9 14.5v5"
    const val SQUARES = "M4 4h6v6H4zM14 4h6v6h-6zM4 14h6v6H4zM14 14h6v6h-6z"
    const val BRUSH = "M20 3 10 13M9 13a4 4 0 0 0-4 4q0 3-2 4 6 1 8-2a4 4 0 0 0 1-4z"
    const val PICTURE = "M3 4h18v16H3zM3 16l5-5 4 4 3-3 6 5M15.5 8h.01"
    const val DOWNLOAD = "M12 3v11M7.5 10 12 14.5 16.5 10M4 16v5h16v-5"
    const val UPLOAD = "M12 15V3M7.5 7.5 12 3l4.5 4.5M4 16v5h16v-5"
    const val PULSE = "M22 12h-4l-3 9L9 3l-3 9H2"
    const val PENCIL = "M4 20l1-5L16 4l4 4L9 19zM13.5 6.5l4 4"
    const val BIN = "M4 6h16M9 6V3h6v3M6.5 6l1 15h9l1-15"
    const val STAR = "M12 3l2.7 5.8 6.3.8-4.6 4.3 1.2 6.2L12 17l-5.6 3.1 1.2-6.2L3 9.6l6.3-.8z"
    const val FOLDER = "M3 5h6l2 3h10v11H3z"
    const val FILE = "M6 2h8l4 4v16H6zM14 2v4h4"
    const val EMPTY = "M2 12l6-7h14v14H8zM12 9.5l5 5M17 9.5l-5 5"
    const val AGAIN = "M20 5v5h-5M19.5 10A8 8 0 1 0 20 14"
    const val CLOCK = "M12 2a10 10 0 1 0 0 20 10 10 0 0 0 0-20zM12 6.5V12l4 2.5"
    const val POSITION = "M12 2v4M12 18v4M2 12h4M18 12h4M12 7a5 5 0 1 0 0 10 5 5 0 0 0 0-10z"
    const val WIFI = "M2 9.5a15 15 0 0 1 20 0M5.3 13a10 10 0 0 1 13.4 0M8.6 16.4a5 5 0 0 1 6.8 0M12 20h.01"
    const val BLUETOOTH = "M7 7l10 10-5 5V2l5 5L7 17"
    const val NOTE = "M9 18V5l11-2v13M6.5 15.5a2.5 2.5 0 1 0 0 5 2.5 2.5 0 0 0 0-5zM17.5 13.5a2.5 2.5 0 1 0 0 5 2.5 2.5 0 0 0 0-5z"
    const val RADIO = "M3 9h18v11H3zM7 9l9-5M8 12.2a2.3 2.3 0 1 0 0 4.6 2.3 2.3 0 0 0 0-4.6zM14 13h4M14 16h4"
    const val CAMERA = "M3 6h12v12H3zM15 10.5l6-3.5v10l-6-3.5"
    const val CAR = "M3 17v-4l2-5.5A2.2 2.2 0 0 1 7.1 6h9.8A2.2 2.2 0 0 1 19 7.5L21 13v4zM3.5 12.5h17M5 17v2.5M19 17v2.5M7 14.8h.01M17 14.8h.01"
    const val FUEL = "M4.5 21V5a2 2 0 0 1 2-2h6a2 2 0 0 1 2 2v16M3 21h13M7.5 7h4v4h-4zM14.5 11.5H16a2 2 0 0 1 2 2V17a1.5 1.5 0 0 0 3 0V9.5L18 6.5"
    const val WARNING = "M12 3 22 20.5H2zM12 10v5M12 18h.01"
    const val FAN =
        "M12 10.2a1.8 1.8 0 1 0 0 3.6 1.8 1.8 0 0 0 0-3.6zM12 10.2C9 7 9.5 3 13 3s3 4-1 7.2M13.8 12c3.2-3 7.2-2.5 7.2 1s-4 3-7.2-1M12 13.8c3 3.2 2.5 7.2-1 7.2s-3-4 1-7.2M10.2 12C7 15 3 14.5 3 11s4-3 7.2 1"
    const val SEAT =
        "M7.5 3.5a1.8 1.8 0 0 0-1.7 2.3l2.7 9.2h7.5a2 2 0 0 1 2 2v.5H8.5a2.5 2.5 0 0 1-2.4-1.8L5 12M8.5 17.5V21M16.5 17.5V21M12.5 3.5q-1.5 1.5 0 3t0 3M16.5 3.5q-1.5 1.5 0 3t0 3"
    const val REAR = "M3 9h18v11H3zM8 17q-2-2 0-5M12 17q-2-2 0-5M16 17q-2-2 0-5M7 5h10"
    const val HEAT = "M4 20h16M7 16q-2.5-3 0-6t0-6M12 16q-2.5-3 0-6t0-6M17 16q-2.5-3 0-6t0-6"
    const val AIR = "M3 9h11a3 3 0 1 0-3-3M3 13h15a3 3 0 1 1-3 3M3 17h7a2 2 0 1 1-2 2"
    const val MASSAGE = "M4 8q4-4 8 0t8 0M4 13q4-4 8 0t8 0M4 18q4-4 8 0t8 0"
    const val SUN =
        "M12 7.5a4.5 4.5 0 1 0 0 9 4.5 4.5 0 0 0 0-9zM12 2v2.5M12 19.5V22M2 12h2.5M19.5 12H22M5 5l1.7 1.7M17.3 17.3 19 19M5 19l1.7-1.7M17.3 6.7 19 5"
    const val MOON = "M20 14.5A8.5 8.5 0 0 1 9.5 4 8.5 8.5 0 1 0 20 14.5z"
    const val CLOUD = "M7 18a4.5 4.5 0 0 1-.5-9 6 6 0 0 1 11.5 1.5A3.8 3.8 0 0 1 17.5 18z"
    const val RAIN = "M7 15a4 4 0 0 1-.5-8A5.5 5.5 0 0 1 17 8.5a3.3 3.3 0 0 1 .5 6.5zM8.5 18l-1 3M12.5 18l-1 3M16.5 18l-1 3"
    const val SNOW = "M7 15a4 4 0 0 1-.5-8A5.5 5.5 0 0 1 17 8.5a3.3 3.3 0 0 1 .5 6.5zM8 19h.01M12 19h.01M16 19h.01M10 22h.01M14 22h.01"
    const val TURN_RIGHT = "M6 21v-8a4 4 0 0 1 4-4h9M14 4l5 5-5 5"

    const val AUTOMATIC = "M12 3a9 9 0 1 0 0 18 9 9 0 0 0 0-18zM8.5 16 12 7.5 15.5 16M9.7 13.2h4.6"
    const val COOLING = "M12 2v20M3.5 7l17 10M20.5 7l-17 10M9.5 3.5 12 6l2.5-2.5M9.5 20.5 12 18l2.5 2.5"
    const val FULL_COOLING = "M9 2v20M2 7l14 10M16 7 2 17M18 5l3-3 3 3M21 2v9"
    const val RECIRCULATE = "M4 12a8 8 0 0 1 13.5-5.8L20 8.5M20 4v4.5h-4.5M20 12a8 8 0 0 1-13.5 5.8L4 15.5M4 20v-4.5h4.5"
    const val FRONT = "M2 16Q12 6 22 16L18 20Q12 15 6 20zM8 9q-2-2 0-4M12 8q-2-2 0-4M16 9q-2-2 0-4"
    const val REAR_PLAIN = "M3 9h18v11H3zM8 17q-2-2 0-5M12 17q-2-2 0-5M16 17q-2-2 0-5"
    const val FOG = "M7 13.5a4 4 0 0 1-.5-8A5.5 5.5 0 0 1 17 7a3.3 3.3 0 0 1 .5 6.5zM5 17.5h14M8 21h8"
    const val THUNDER = "M7 15a4 4 0 0 1-.5-8A5.5 5.5 0 0 1 17 8.5a3.3 3.3 0 0 1 .5 6.5M12.5 11.5l-3 5h5l-3 5"
    const val TURN_LEFT = "M18 21v-8a4 4 0 0 0-4-4H5M10 4 5 9l5 5"
    const val STRAIGHT = "M12 21V4M7 9l5-5 5 5"
    const val SLIGHT_RIGHT = "M8 21v-6a5 5 0 0 1 1.5-3.5L17 4M10.5 4H17v6.5"
    const val SLIGHT_LEFT = "M16 21v-6a5 5 0 0 0-1.5-3.5L7 4M13.5 4H7v6.5"
    const val SHARP_RIGHT = "M6 21V8a3 3 0 0 1 5.1-2.1L18 13M18 6.5V13h-6.5"
    const val SHARP_LEFT = "M18 21V8a3 3 0 0 0-5.1-2.1L6 13M6 6.5V13h6.5"
    const val U_TURN_LEFT = "M18 21V9a5 5 0 0 0-10 0v9M3.5 13.5 8 18l4.5-4.5"
    const val U_TURN_RIGHT = "M6 21V9a5 5 0 0 1 10 0v9M11.5 13.5 16 18l4.5-4.5"
    const val FORK_RIGHT = "M11 21v-7l7-8M11 14 5 7M12.5 5.5 18 6l.5 5.5"
    const val FORK_LEFT = "M13 21v-7L6 6M13 14l6-7M11.5 5.5 6 6l-.5 5.5"
    const val MERGE = "M12 4v5c0 6-6 5-6 12M12 9c0 6 6 5 6 12M7.5 8.5 12 4l4.5 4.5"
    const val ROUNDABOUT = "M11 22v-5.5M11 7.5a4.5 4.5 0 1 0 0 9 4.5 4.5 0 0 0 0-9zM14.2 8.8 20 3M15 3h5v5"
    const val DESTINATION = "M12 21.5s7-6.8 7-12a7 7 0 0 0-14 0c0 5.2 7 12 7 12zM12 7a2.5 2.5 0 1 0 0 5 2.5 2.5 0 0 0 0-5z"

    const val WHEEL =
        "M12 2a10 10 0 1 0 0 20 10 10 0 0 0 0-20zM12 4.4a7.6 7.6 0 0 1 7.4 5.9c-2.4-.4-4.5-.6-7.4-.6s-5 .2-7.4.6A7.6 7.6 0 0 1 12 4.4zM4.5 12.7c2.7.3 4.7 2.6 5.3 6.6a7.6 7.6 0 0 1-5.3-6.6zM19.5 12.7a7.6 7.6 0 0 1-5.3 6.6c.6-4 2.6-6.3 5.3-6.6z"
    const val PREVIOUS = "M18.5 5v14L8.5 12zM5.5 5h2.2v14H5.5z"
    const val NEXT = "M5.5 5v14l10-7zM16.3 5h2.2v14h-2.2z"
    const val PLAY = "M7.5 4.5v15l11.5-7.5z"
    const val PAUSE = "M6.5 4.5h3.6v15H6.5zM13.9 4.5h3.6v15h-3.6z"
    const val GRID =
        "M5 2.9a2.1 2.1 0 1 0 0 4.2 2.1 2.1 0 0 0 0-4.2zM12 2.9a2.1 2.1 0 1 0 0 4.2 2.1 2.1 0 0 0 0-4.2zM19 2.9a2.1 2.1 0 1 0 0 4.2 2.1 2.1 0 0 0 0-4.2zM5 9.9a2.1 2.1 0 1 0 0 4.2 2.1 2.1 0 0 0 0-4.2zM12 9.9a2.1 2.1 0 1 0 0 4.2 2.1 2.1 0 0 0 0-4.2zM19 9.9a2.1 2.1 0 1 0 0 4.2 2.1 2.1 0 0 0 0-4.2zM5 16.9a2.1 2.1 0 1 0 0 4.2 2.1 2.1 0 0 0 0-4.2zM12 16.9a2.1 2.1 0 1 0 0 4.2 2.1 2.1 0 0 0 0-4.2zM19 16.9a2.1 2.1 0 1 0 0 4.2 2.1 2.1 0 0 0 0-4.2z"
    const val MAPS =
        "M12 2.2a7.3 7.3 0 0 0-7.3 7.3c0 5.2 7.3 12.3 7.3 12.3s7.3-7.1 7.3-12.3A7.3 7.3 0 0 0 12 2.2zM12 6.8a2.7 2.7 0 1 1 0 5.4 2.7 2.7 0 0 1 0-5.4z"
    const val RADIO_APP =
        "M16.6 2.3 17.4 4.1 10.3 7.5H19a2.5 2.5 0 0 1 2.5 2.5v9a2.5 2.5 0 0 1-2.5 2.5H5A2.5 2.5 0 0 1 2.5 19v-9a2.5 2.5 0 0 1 2.2-2.5zM8.3 11.2a3.3 3.3 0 1 0 0 6.6 3.3 3.3 0 0 0 0-6.6zM14 11.5h4.7v1.8H14zM14 15.6h4.7v1.8H14z"
    const val PHONE =
        "M6.6 10.8c1.4 2.8 3.8 5.1 6.6 6.6l2.2-2.2c.3-.3.7-.4 1-.2 1.1.4 2.3.6 3.6.6.6 0 1 .4 1 1V20c0 .6-.4 1-1 1C10.6 21 3 13.4 3 4c0-.6.4-1 1-1h3.5c.6 0 1 .4 1 1 0 1.2.2 2.4.6 3.6.1.4 0 .7-.2 1z"
    const val DASHCAM =
        "M4.3 5.8h9.2A2.5 2.5 0 0 1 16 8.3v7.4a2.5 2.5 0 0 1-2.5 2.5H4.3a2.5 2.5 0 0 1-2.5-2.5V8.3a2.5 2.5 0 0 1 2.5-2.5zM17.5 10.4 22.2 7.3v9.4l-4.7-3.1z"
    const val MUSIC = "M9 4.6 20 2.4V16.2a3.2 3.2 0 1 1-2-3V7.3L11 8.7V18.6a3.2 3.2 0 1 1-2-3z"
    const val PODCASTS =
        "M12 2.2a3.7 3.7 0 0 1 3.7 3.7v5.6a3.7 3.7 0 0 1-7.4 0V5.9A3.7 3.7 0 0 1 12 2.2zM5.2 11h2a4.8 4.8 0 0 0 9.6 0h2a6.8 6.8 0 0 1-5.7 6.7V21.8h-2.2v-4.1A6.8 6.8 0 0 1 5.2 11z"
    const val AUDIOBOOKS =
        "M2.3 5.3C5.4 4.1 8.7 4.3 11.2 5.9v13.7C8.7 18 5.4 17.8 2.3 19zM21.7 5.3C18.6 4.1 15.3 4.3 12.8 5.9v13.7c2.5-1.6 5.8-1.8 8.9-.6z"
    const val BLUETOOTH_APP =
        "M11 1.5 18 7.3 13.3 12 18 16.7 11 22.5V14.3L7.3 18 5.8 16.5 10.3 12 5.8 7.5 7.3 6 11 9.7zM13.1 6v3.7L15 7.5zM13.1 14.3V18L15 16.5z"
    const val BROWSER = "M12 2a10 10 0 1 0 0 20 10 10 0 0 0 0-20zM17.3 6.7 14 14 6.7 17.3 10 10zM12 10.8a1.2 1.2 0 1 0 0 2.4 1.2 1.2 0 0 0 0-2.4z"
    const val EQUALISER = "M4.3 10.5h3.6V20H4.3zM10.2 4h3.6v16h-3.6zM16.1 13h3.6v7h-3.6z"
    const val FILES = "M2.5 6.5a2 2 0 0 1 2-2h5l2.2 2.7h7.8a2 2 0 0 1 2 2v8.3a2 2 0 0 1-2 2h-15a2 2 0 0 1-2-2z"
    const val BUTTONS = "M9 2.5h6V9h6.5v6H15v6.5H9V15H2.5V9H9zM12 10.3a1.7 1.7 0 1 0 0 3.4 1.7 1.7 0 0 0 0-3.4z"
    const val VIDEO = "M5 4h14a2.5 2.5 0 0 1 2.5 2.5v11A2.5 2.5 0 0 1 19 20H5a2.5 2.5 0 0 1-2.5-2.5v-11A2.5 2.5 0 0 1 5 4zM10 8.2v7.6l6.3-3.8z"
}
