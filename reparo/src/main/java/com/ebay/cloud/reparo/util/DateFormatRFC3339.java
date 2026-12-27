package com.ebay.cloud.reparo.util;

import org.joda.time.format.DateTimeFormat;
import org.joda.time.format.DateTimeFormatter;

import java.util.Date;

/**
 * @author vbalandin
 */
public class DateFormatRFC3339 
{
    private static DateTimeFormatter formatter = DateTimeFormat.forPattern("yyyy-MM-dd'T'HH:mm:ssZZ");

    public static synchronized Date parse(String date) {
        if (date == null) {
            return null;
        }

        return formatter.parseDateTime(date).toDate();
    }

    public static synchronized String print(final long time) {
        return formatter.print(time);
    }
}
