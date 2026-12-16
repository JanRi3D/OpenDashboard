package me.ri3d.opendashboard.provider;

import me.ri3d.opendashboard.provider.IProviderCallback;

/**
 * What the launcher says to a car data app (spec/format/providers.md). Every call returns at once: an app that
 * hangs cannot hold up the launcher.
 *
 * The numbers are part of the interface. New calls get new ones; nothing is ever renumbered.
 */
oneway interface IProvider {
    /** Answered with onConnected, or with onRefused if the user has not allowed this caller. */
    void connect(int version, IProviderCallback callback) = 1;

    /**
     * The values wanted from now on, instead of those before; none means: rest. For each key, the milliseconds
     * between two values at most, and the milliseconds after which an unconfirmed one is old.
     */
    void subscribe(in String[] keys, in int[] intervals, in int[] lifetimes) = 2;

    /** Carry out a command. [kind] says which of the arguments counts. Answered with onResult and the same [call]. */
    void invoke(int call, String command, int kind, double number, String text) = 3;

    void disconnect() = 4;
}
