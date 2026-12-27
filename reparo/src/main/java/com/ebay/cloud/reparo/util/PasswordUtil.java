package com.ebay.cloud.reparo.util;
import java.math.BigInteger;
import java.security.MessageDigest;
import java.security.SecureRandom;

import org.apache.commons.lang.StringUtils;

/*
** Util class for password encryption
*/
public class PasswordUtil {
    private static volatile SecureRandom s_random = new SecureRandom();

    public static synchronized String encrypt(final String source) throws Exception {
        if (StringUtils.isEmpty(source)) {
            LOG.INFO(PasswordUtil.class, "Nothing to encrypt");
            return null;
        }

        String hashValue = "";
        try {
            MessageDigest msgDigest = MessageDigest.getInstance("SHA");
            byte[] bytes = msgDigest.digest(source.getBytes());

            StringBuilder buffer = new StringBuilder();
            for (int i = 0; i < bytes.length; i++) {
                if ((bytes[i] & 0xff) < 0x10) {
                    buffer.append("0");
                }
                buffer.append(Long.toString(bytes[i] & 0xff, 16));
            }
            hashValue = buffer.toString();
        } catch (Exception e) {
            LOG.ERROR(PasswordUtil.class, "Failure Encrypt " + source);
        }
        return hashValue;
    }

    public static synchronized String random() throws Exception {
        BigInteger bint = new BigInteger(130, s_random);
        return bint.toString(32);
    }
}
