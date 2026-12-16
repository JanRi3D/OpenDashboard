package me.ri3d.opendashboard.provider;

/** What a car data app says to the launcher. Plain numbers and texts only: there is nothing in them to unpack. */
oneway interface IProviderCallback {
    void onConnected(int version) = 1;

    void onRefused() = 2;

    /**
     * One value per key. [kinds] says where it is: numbers (also 0 and 1 for false and true), texts, or nowhere;
     * then numbers holds the reason. [measured] is SystemClock.elapsedRealtime() of the moment it was true.
     */
    void onValues(in String[] keys, in int[] kinds, in double[] numbers, in String[] texts, in long[] measured) = 3;

    /** How the connection to the car is, with a sentence for the user. */
    void onState(int state, String text) = 4;

    void onResult(int call, int result, String text) = 5;
}
