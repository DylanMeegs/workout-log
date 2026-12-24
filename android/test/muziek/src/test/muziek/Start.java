package test.muziek;

/** Alleen voor de test: speelt een toon als muziek, zodat te zien is of Android hem zachter zet. */
public class Start extends android.app.Activity {
    @Override protected void onCreate(android.os.Bundle b) {
        super.onCreate(b);
        startForegroundService(new android.content.Intent(this, Speler.class));
    }
}
