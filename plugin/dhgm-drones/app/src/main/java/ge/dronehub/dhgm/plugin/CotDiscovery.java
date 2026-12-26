package ge.dronehub.dhgm.plugin;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * LAN auto-discovery-ის CoT პარსინგი — pure Java, JVM-ზე ტესტირებადი
 * ({@code tools/run-plugin-jvm-tests.sh}).
 *
 * <p>წყაროდ მხოლოდ DHGM დრონის CoT event ითვლება: {@code <event … uid="DHGM.<sysid>" …>}.
 * ადრე ნებისმიერი პაკეტი, რომელშიც "DHGM" ან "DH-" ეწერა (მაგ. GeoChat-ის შეტყობინება),
 * გამომგზავნის IP-ს bridge-ად აქცევდა და prefs-ში ინახავდა.
 */
public final class CotDiscovery {

    /** event-ის გახსნის ტეგი, რომლის uid DHGM დრონისაა (ატრიბუტების რიგი თავისუფალია). */
    private static final Pattern DHGM_EVENT =
            Pattern.compile("<event\\b[^>]*\\buid=[\"']DHGM\\.\\d+[\"']");

    /** bridge-ის {@code <__dhgm_source … tcp_port="8790"/>} (GCS-ს შეიძლება არ ჰქონდეს). */
    private static final Pattern TCP_PORT =
            Pattern.compile("<__dhgm_source\\b[^>]*\\btcp_port=[\"'](\\d{1,5})[\"']");

    private CotDiscovery() {
    }

    /**
     * @param datagram  multicast-იდან მიღებულ ტექსტი.
     * @param senderIp  გამომგზავნის IP.
     * @return {@code ip:port}, თუ ეს DHGM დრონის CoT-ია; სხვა შემთხვევაში null.
     */
    public static String bridgeAddress(String datagram, String senderIp) {
        if (datagram == null || senderIp == null || senderIp.isEmpty()) return null;
        if (!DHGM_EVENT.matcher(datagram).find()) return null;
        int port = HostPortParser.DEFAULT_PORT;
        Matcher m = TCP_PORT.matcher(datagram);
        if (m.find()) {
            port = HostPortParser.parsePort(m.group(1), HostPortParser.DEFAULT_PORT);
        }
        return senderIp + ":" + port;
    }
}
