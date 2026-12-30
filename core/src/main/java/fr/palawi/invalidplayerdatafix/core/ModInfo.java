package fr.palawi.invalidplayerdatafix.core;

public final class ModInfo {
    public static final String MOD_ID = "invalidplayerdatafix";

    private ModInfo() {}

    public static String loadedLine(String loader, String band) {
        if (loader == null || loader.isBlank()) {
            throw new IllegalArgumentException("loader must not be blank");
        }
        if (band == null || band.isBlank()) {
            throw new IllegalArgumentException("band must not be blank");
        }
        return "[" + MOD_ID + "] loaded on " + loader + ", band " + band;
    }
}
