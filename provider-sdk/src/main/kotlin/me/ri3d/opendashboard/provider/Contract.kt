package me.ri3d.opendashboard.provider

/** Names and numbers both sides agree on. They never change their meaning; new ones may be added. */
object Contract {
    /** The version of the interface this library speaks. */
    const val VERSION = 1

    /** The intent a car data app's service answers to. */
    const val ACTION_PROVIDE = "me.ri3d.opendashboard.provider.PROVIDE"

    /** Opens the question whether the caller may use a source. */
    const val ACTION_CONNECT = "me.ri3d.opendashboard.provider.CONNECT"

    /** In the manifest of the service: the file that describes what it offers, as `android:resource`. */
    const val META_DESCRIPTION = "me.ri3d.opendashboard.provider"

    /** In the manifest of the service: the activity for its settings, if it has any. The launcher opens it after connecting. */
    const val META_SETTINGS = "me.ri3d.opendashboard.provider.SETTINGS"

    /** With [ACTION_CONNECT]: the class name of the service. */
    const val EXTRA_SERVICE = "service"

    /**
     * With the intent that binds to a source or opens its settings: the language the launcher speaks, such as `de`.
     * The user can choose it there, so it need not be Android's.
     */
    const val EXTRA_LANGUAGE = "language"
}

/** Where a value is in the arrays of `onValues` and `invoke`. */
object Kinds {
    /** There is no value; the number says why, one of [Reason]. */
    const val NONE = 0
    const val NUMBER = 1
    const val BOOLEAN = 2
    const val TEXT = 3

    /** A JSON list of objects as text, for `vehicle.warnings`. */
    const val LIST = 4
}

/** Why there is no value. */
object Reason {
    const val LOADING = 2

    /** Not now, for example because the ignition is off. */
    const val UNAVAILABLE = 3

    /** Never: this car does not have it. */
    const val UNSUPPORTED = 4

    /** A permission is missing. */
    const val DENIED = 5
    const val ERROR = 6
}

/** How the connection between the app and the car is. */
object State {
    const val READY = 0
    const val CONNECTING = 1

    /** The user has to do something in the app's settings. */
    const val NEEDS_SETTINGS = 2
    const val FAILED = 3
}

/** What became of a command. */
object Result {
    const val DONE = 0

    /** Not now, for example while driving. */
    const val REFUSED = 1
    const val FAILED = 2
    const val UNKNOWN_COMMAND = 3
}
