/*
 * watchz (React Native version) - IpUtil.java
 *
 * Lists the phone's IPv4 addresses, so the host can show which address the guest
 * should use. The Java app has the same list inside LocalServer.localIpv4();
 * this is a small copy so the React Native version does not need that whole file.
 */
package com.wotchz.rn;

import java.net.Inet4Address;
import java.net.InetAddress;
import java.net.NetworkInterface;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

public class IpUtil {

    public static List<String> localIpv4() {
        List<String> out = new ArrayList<>();
        try {
            for (NetworkInterface n : Collections.list(NetworkInterface.getNetworkInterfaces())) {
                if (!n.isUp()) continue;
                String nm = n.getName() == null ? "" : n.getName();
                if (!(nm.startsWith("wlan") || nm.startsWith("ap") || nm.startsWith("swlan")
                        || nm.startsWith("eth") || nm.startsWith("p2p"))) continue;
                for (InetAddress a : Collections.list(n.getInetAddresses())) {
                    if (a instanceof Inet4Address && !a.isLoopbackAddress()) {
                        String ip = a.getHostAddress();
                        if (ip != null && !ip.startsWith("169.254.")) out.add(ip);
                    }
                }
            }
        } catch (Throwable ignored) { }
        return out;
    }
}
