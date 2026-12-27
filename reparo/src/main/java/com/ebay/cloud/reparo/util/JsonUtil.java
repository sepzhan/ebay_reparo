package com.ebay.cloud.reparo.util;

public class JsonUtil
{
    public static String escapeMessage(String val)
    {
        if (val == null) {
            return val;
        }

        return val.replaceAll("\"", "'")
            .replaceAll("\n", " ")
            .replaceAll("\r", " ")
            .replaceAll("\t", " ");
    }

    public static String escape(String val)
    {
        if (val == null) {
            return val;
        }

        return val.replaceAll("\"", "'")
            .replaceAll("\n", "%x6E")
            .replaceAll("\r", "%x72")
            .replaceAll("\t", "%x74");
    }
}
