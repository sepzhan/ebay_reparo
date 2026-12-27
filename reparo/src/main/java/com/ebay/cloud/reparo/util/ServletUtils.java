package com.ebay.cloud.reparo.util;

import org.apache.commons.lang.StringUtils;
import javax.servlet.http.*;
import java.net.URLEncoder;

final public class ServletUtils {
    public static long parseLong(String s, long def) {
        if ((s == null) || (StringUtils.isEmpty(s)))
            return def;
        try {
            return Long.parseLong(s);
        } catch (NumberFormatException nfe) {
            //ignored
        }
        return def;
    }

    public static float parseFloat(String s, float def) {
        if ((s == null) || (StringUtils.isEmpty(s)))
            return def;

        try {
            return Float.parseFloat(s);
        } catch (NumberFormatException nfe) {
            //ignored
        }
        return def;
    }

    public static double parseDouble(String s, double def) {
        if ((s == null) || (StringUtils.isEmpty(s)))
            return def;

        try {
            return Double.parseDouble(s);
        } catch (NumberFormatException nfe) {
            //ignored
        }
        return def;
    }

    public static int parseInt(String s, int def) {
        if ((s == null) || (StringUtils.isEmpty(s)))
            return def;

        try {
            return Integer.parseInt(s);
        } catch (NumberFormatException nfe) {
            //ignored
        }
        return def;
    }

    public static boolean parseBoolean(String s, boolean dflt) {
        if (s == null) 
            return dflt;

        // No argument provided, assume TRUE, i.e. health?checkup
        if (StringUtils.isEmpty(s))
            return true;
        return parseBoolean(s);
    }

    public static boolean parseBoolean(String s) {
        if (StringUtils.isBlank(s)) {
            return false;
        }

        return "on".equalsIgnoreCase(s) ||
               "true".equalsIgnoreCase(s) ||
               "t".equalsIgnoreCase(s) ||
               "1".equalsIgnoreCase(s) ||
               "yes".equalsIgnoreCase(s) ||
               "y".equalsIgnoreCase(s) ||
               "checked".equalsIgnoreCase(s);

    }

    public static String formatTimePeriod(long millis) {
        if (millis > 60000)
            return "" + Math.round((float) millis / 6000) / (float) 10 + " m";
        else if (millis > 1000)
            return "" + Math.round((float) millis / 100) / (float) 10 + " s";
        else
            return "" + millis + " ms";
    }

    public static String formatString(final String s, int maxlen, boolean dotdotdot) {
        if (StringUtils.isBlank(s)) {
            return "";
        }
        if (s.length() < maxlen) {
            return s;
        }
        return s.substring(0, maxlen) + (dotdotdot ? "..." : "");
    }

    public static boolean hasCookie(HttpServletRequest request, final String name) {
        try {
            Cookie cookies[] = request.getCookies();
            if (cookies != null) {
                for (Cookie c : cookies) {
                    if (c.getName().equals(name) && 
                        !StringUtils.isBlank(c.getValue()) &&
                        !"null".equalsIgnoreCase(c.getValue()) &&
                        !"empty".equalsIgnoreCase(c.getValue())) {
                        return true;
                    }
                }
            }
        } catch (Exception e) {
            LOG.DEBUG(ServletUtils.class, e, "Failure processing cookies for: " + name);
        }
        return false;
    }

    public static String getCookie(HttpServletRequest request, final String name) {
        try {
            Cookie cookies[] = request.getCookies();
            if (cookies != null) {
                for (Cookie c : cookies) {
                    if (c.getName().equals(name) && 
                        !StringUtils.isBlank(c.getValue()) &&
                        !"null".equalsIgnoreCase(c.getValue()) &&
                        !"empty".equalsIgnoreCase(c.getValue())) {
                        return (String)c.getValue();
                    }
                }
            }
        } catch (Exception e) {
            LOG.DEBUG(ServletUtils.class, e, "Failure getting cookie: " + name);
        }
        return null;
    }
    
    public static boolean isPaypal(HttpServletRequest request, final String name) {
        String src = getCookie(request,name);
        if (StringUtils.isNotBlank(src) && "PayPal".equalsIgnoreCase(src)) {
            return true;
        }
        return false;
    }

    public static void setCookie(HttpServletResponse response, final String name, String value,
        int maxDays) {
        Cookie c = new Cookie(name, value);
        c.setPath("/");
        c.setMaxAge(24*60*60*maxDays);
        response.addCookie(c);
    }

    public static String formatMailto(final String email) {
        if (StringUtils.isBlank(email)) {
            return "";
        }
        if (email.trim().indexOf(' ') > 0) {
            return email;
        }

        return "<a href=\"mailto:" + ServletUtils.formatEmail(email) + "\">" + email + "</a>";
    }

    public static void appendEmail(StringBuilder buf, final String email) {
        String m = ServletUtils.formatEmail(email);
        if (StringUtils.isBlank(m)) {
            return;
        }

        if (buf.indexOf(m) < 0) {
            if (buf.length() > 0) {
                buf.append("; ");
            }
            buf.append(m);
        }
    }

    public static String formatEmail(final String email) {
        if (StringUtils.isBlank(email)) {
            return "";
        }

        if (email.trim().indexOf(' ') > 0) {
            return "";
        }

        String mailto = email;
        if (email.indexOf('@') < 0) {
            mailto += "@ebay.com";
        }
        return mailto;
    }

    public static String urlEncode(final String val) throws Exception {
        if (StringUtils.isBlank(val)) {
            return "";
        }
        return URLEncoder.encode(val, "UTF-8").replaceAll("\\+", "%20");
    }
}
