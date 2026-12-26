package ge.dronehub.dhgm.plugin;

import java.util.HashSet;
import java.util.Set;

/**
 * ტელემეტრიის დაკარგვის გაფრთხილება ერთხელ თითო დაკარგვაზე — pure Java, JVM-ზე
 * ტესტირებადი. thread-safe არ არის: მხოლოდ main thread-იდან (DronePanel).
 */
final class LinkLossTracker {

    private final Set<Integer> notified = new HashSet<>();

    /** დრონი ძველია/დაკარგულია; true — პირველად ამ დაკარგვაზე (alert უნდა დაირეკოს). */
    boolean onLost(int sysid) {
        return notified.add(sysid);
    }

    /** ახალი ტელემეტრია მოვიდა — შემდეგი დაკარგვა ისევ გააფრთხილებს. */
    void onFresh(int sysid) {
        notified.remove(sysid);
    }

    /**
     * დაკარგვად მონიშვნა alert-ის გარეშე (მომხმარებლის მიერ ხელახლა დაკავშირება/გათიშვა).
     */
    void suppress(int sysid) {
        notified.add(sysid);
    }

    void remove(int sysid) {
        notified.remove(sysid);
    }

    void clear() {
        notified.clear();
    }
}
