package com.ebay.cloud.reparo.util;

import org.apache.commons.lang.ArrayUtils;
import org.apache.commons.lang.StringUtils;

import javax.xml.datatype.DatatypeConfigurationException;
import javax.xml.datatype.DatatypeFactory;
import javax.xml.datatype.XMLGregorianCalendar;
import java.text.ParseException;
import java.text.ParsePosition;
import java.text.SimpleDateFormat;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.Date;
import java.util.Calendar;
import java.util.GregorianCalendar;

import org.apache.commons.lang.time.FastDateFormat;
import org.apache.commons.lang.time.DateFormatUtils;
import org.apache.commons.lang.time.DurationFormatUtils;

public class DateUtil {
    public static final FastDateFormat monf = FastDateFormat.getInstance("yyyy-MM");
    public static final FastDateFormat dayf = FastDateFormat.getInstance("yyyy-MM-dd");
    public static final FastDateFormat df = FastDateFormat.getInstance("yyyy-MM-dd HH:mm:ss z");
    public static final FastDateFormat localdf = FastDateFormat.getInstance("yyyy-MM-dd HH:mm:ss");
    public static final FastDateFormat tracedf = FastDateFormat.getInstance("yyyy-MM-dd HH:mm:ss SSS zzzz");
    public static final FastDateFormat gdf = FastDateFormat.getInstance("yyyy-MM-dd'T'HH:mm:ss");
    public static final FastDateFormat tzf = FastDateFormat.getInstance("yyyy-MM-dd'T'HH:mm:ss'Z'");
    public static final FastDateFormat seldf  = FastDateFormat.getInstance("MM/dd/yyyy");
    public static final FastDateFormat ISO_DATE = DateFormatUtils.ISO_DATE_FORMAT;
    public static final FastDateFormat ISO_DATE_TIME_ZONE = DateFormatUtils.ISO_DATE_TIME_ZONE_FORMAT;
    public static final FastDateFormat ISO_DATETIME = DateFormatUtils.ISO_DATETIME_FORMAT;
    public static final FastDateFormat ISO_DATETIME_TIME_ZONE = DateFormatUtils.ISO_DATETIME_TIME_ZONE_FORMAT;

    public static final String[] DATE_PATTERNS =
        { "yyyy-MM-dd", "yyyy.MM.dd", "yyyyMMdd", "MMM d, yyyy", "MM/dd/yyyy" };

    public static final String[] TIMESTAMP_PATTERNS =
        { "yyyy-MM-dd HH:mm", "yyyy-MM-dd HH:mm:ss", "yyyy-MM-dd HH:mm:ss.SSS", "yyyy-MM-dd HH:mm:ss.SSS z",
          "yyyy-MM-dd HH:mm:ss.SSS Z", "yyyy-MM-dd HH:mm:ss z", "yyyy-MM-dd HH:mm:ss Z",
          "yyyy-MM-dd HH:mm z", "yyyy-MM-dd HH:mm Z", "yyyy-MM-dd'T'HH:mm:ss", "yyyy-MM-dd'T'HH:mm:ssZZ" ,"MM/dd/yyyy HH:mm:ss", "yyyy-MM-dd'T'HH:mm:ss.000+0000"};

    private static String[] ALL_PATTERNS = null;
    static {
        DateUtil.ALL_PATTERNS =
            (String[]) ArrayUtils.addAll(DateUtil.DATE_PATTERNS, DateUtil.TIMESTAMP_PATTERNS);
    }

    private static final DatatypeFactory datatypeFactory;
    private static final int YEAR_IN_SECONDS = 365 * 24 * 60 * 60;
    private static final int DAY_IN_SECONDS = 24 * 60 * 60;
    private static final int HOUR_IN_SECONDS = 60 * 60;
    private static final int MINUTE_IN_SECONDS = 60;

    static {
        try {
            datatypeFactory = DatatypeFactory.newInstance();
        } catch (DatatypeConfigurationException e) {
            throw new IllegalStateException(e);
        }
    }

    public static String today() {
        Calendar c = Calendar.getInstance();
        return dayf.format(c);
    }

    public static String yesterday() {
        Calendar c = Calendar.getInstance();
        c.add(Calendar.DAY_OF_YEAR, -1);
        return dayf.format(c);
    }

    public static String day(Calendar cal) {
        if (cal == null)
            return dayf.format(Calendar.getInstance());
        return dayf.format(cal);
    }
    public static String day(long epocmsec) {
        return dayf.format(new Date(epocmsec));
    }
    public static String day(java.util.Date date) {
        if (date == null)
            return dayf.format(new Date());
        return dayf.format(date);
    }

    public static String month(Calendar cal) {
        if (cal == null)
            return monf.format(Calendar.getInstance());
        return monf.format(cal);
    }

    public static String format(Calendar cal) {
        if (cal == null)
            return df.format(Calendar.getInstance());
        return df.format(cal);
    }
    public static String formatLocal(Calendar cal) {
        if (cal == null)
            return localdf.format(Calendar.getInstance());
        return localdf.format(cal);
    }
    public static String formatShort(Calendar cal) {
        if (cal == null)
            return dayf.format(Calendar.getInstance());
        return dayf.format(cal);
    }

    public static String traceFormat(Calendar cal) {
        if (cal == null)
            return tracedf.format(Calendar.getInstance());
        return tracedf.format(cal);
    }

    public static String now() {
        return format(new Date());
    }

    public static String format(java.util.Date date) {
        if (date == null)
            return df.format(new Date());
        return df.format(date);
    }
    public static String formatLocal(java.util.Date date) {
        if (date == null)
            return localdf.format(new Date());
        return localdf.format(date);
    }
    public static String formatShort(java.util.Date date) {
        if (date == null)
            return dayf.format(new Date());
        return dayf.format(date);
    }

    public static String formatSel(java.util.Date date){
    	 if (date == null)
             return seldf.format(new Date());
         return seldf.format(date);
    }
    public static String format(long epocmsec) {
        return format(new Date(epocmsec));
    }
    public static String formatLocal(long epocmsec) {
        return formatLocal(new Date(epocmsec));
    }
    public static String formatShort(long epocmsec) {
        return formatShort(new Date(epocmsec));
    }

    public static String format(final XMLGregorianCalendar xcal) {
        java.util.Date dt = xcal.toGregorianCalendar().getTime();
        return format(dt);
    }
    public static String formatLocal(final XMLGregorianCalendar xcal) {
        java.util.Date dt = xcal.toGregorianCalendar().getTime();
        return formatLocal(dt);
    }
    public static String formatShort(final XMLGregorianCalendar xcal) {
        java.util.Date dt = xcal.toGregorianCalendar().getTime();
        return formatShort(dt);
    }

    public static String formatDate(XMLGregorianCalendar xcal) {
        return formatDate(xcal.toGregorianCalendar().getTime());
    }
    public static String formatDate(java.util.Date dt) {
        return gdf.format(dt);
    }

    public static String formatTZDate(Date date){
    	return tzf.format(date);
    }
    public static String dayChange(final String datestr, int days) {
        if (StringUtils.isBlank(datestr)) {
            return datestr;
        }
        try {
            String d = datestr;
            int pos = d.indexOf(' ');
            if (pos > 0) {
                d = datestr.substring(0, pos);
            }
            Date cdate = DateUtil.parse(d);
            Calendar c = Calendar.getInstance();
            c.setTime(cdate);
            c.add(Calendar.DAY_OF_YEAR, days);
            return DateUtil.format(c);
        } catch (Exception e) {
            LOG.WARN(DateUtil.class, "Failure changing days: " + datestr + " by " + days);
        }
        return datestr;
    }

    public static int daysBefore(String datestr) {
        if (StringUtils.isBlank(datestr)) {
            return 0;
        }
        try {
            String d = datestr;
            int pos = d.indexOf(' ');
            if (pos > 0) {
                d = datestr.substring(0, pos);
            }
            Date sdate = DateUtil.parse(d);
            Calendar startDate = Calendar.getInstance();
            startDate.setTime(sdate);
            return DateUtil.daysBetween(startDate, Calendar.getInstance());
        } catch (Exception e) {
            LOG.WARN(DateUtil.class, "Failure checking days before: " + datestr);
        }
        return 0;
    }

    public static int daysBetween(String startStr, String endStr) {
        if (StringUtils.isBlank(startStr) || StringUtils.isBlank(endStr)) {
            return 0;
        }
        try {
            String d = startStr;
            int pos = d.indexOf(' ');
            if (pos > 0) {
                d = startStr.substring(0, pos);
            }
            Date sdate = DateUtil.parse(d);
            Calendar startDate = Calendar.getInstance();
            startDate.setTime(sdate);

            d = endStr;
            pos = d.indexOf(' ');
            if (pos > 0) {
                d = endStr.substring(0, pos);
            }
            Date edate = DateUtil.parse(d);
            Calendar endDate = Calendar.getInstance();
            endDate.setTime(edate);

            return DateUtil.daysBetween(startDate, endDate);
        } catch (Exception e) {
            LOG.WARN(DateUtil.class, "Failure checking days between: " + 
                startStr + " and "+ endStr);
        }
        return 0;
    }

    public static int daysBetween(Calendar startDate, Calendar endDate) {
        Calendar date = (Calendar) startDate.clone();  
        int daysBetween = 0;  
        while (date.before(endDate)) 
        {
            date.add(Calendar.DAY_OF_MONTH, 1);  
            daysBetween++;  
        }  
        return daysBetween;  
    }  

    public static int secondsSince(String datestr) {
        if (StringUtils.isBlank(datestr)) {
            return 0;
        }
        try {
            Date sdate = DateUtil.parse(datestr);
            Calendar startDate = Calendar.getInstance();
            startDate.setTime(sdate);
            return (int)((Calendar.getInstance().getTimeInMillis() - startDate.getTimeInMillis()) / 1000);
        } catch (Exception e) {
            LOG.WARN(DateUtil.class, "Failure checking seconds since: " + datestr);
        }
        return 0;
    }

    public static XMLGregorianCalendar newXMLGregorianCalendar(final Integer cTime) {
        final GregorianCalendar calendar = new GregorianCalendar();
        if (cTime != null) {
            calendar.setTime(new Date(cTime.longValue() * 1000));
        }
        return datatypeFactory.newXMLGregorianCalendar(calendar);
    }

    public static XMLGregorianCalendar newXMLGregorianCalendar(final String date, 
        boolean seconds) {
        final GregorianCalendar calendar = new GregorianCalendar();
        try {
            if (date != null) {
                long d = Long.parseLong(date);
                if (seconds) {
                    d = d * 1000;
                }
                calendar.setTime(new Date(d));
            }
        } catch (Exception e) {
            //ignore
        }

        return datatypeFactory.newXMLGregorianCalendar(calendar);
    }

    public static XMLGregorianCalendar newXMLGregorianCalendar(final Date date) {
        final GregorianCalendar calendar = new GregorianCalendar();
        calendar.setTime(date);

        return datatypeFactory.newXMLGregorianCalendar(calendar);
    }

    public static String duration(final long msec) {
        String d = DurationFormatUtils.formatDurationHMS(msec);
        int pos = d.lastIndexOf(".");
        return d.substring(0, pos);
    }
 
    private static String getSuffix(long number) {
        return (number > 1) ? "s" : "";
    }
    
    public static String formatDuration(long millis) {
        if (millis < 0) {
            throw new IllegalArgumentException("Duration must be greater than zero!");
        }

        StringBuffer buf = new StringBuffer();
        long temp = millis / 1000;
        int years = (int) Math.floor(temp / YEAR_IN_SECONDS);
        if (years > 0) {
        	buf.append(years).append(" year").append(getSuffix(years)).append(" ");
        }
        int days = (int) Math.floor((temp %= YEAR_IN_SECONDS) / DAY_IN_SECONDS);
        if (days > 0) {
        	buf.append(days).append(" day").append(getSuffix(days)).append(" ");
        }
        int hours = (int) Math.floor((temp %= DAY_IN_SECONDS) / HOUR_IN_SECONDS);
        if (hours > 0) {
        	buf.append(hours).append(" hour").append(getSuffix(hours)).append(" ");
        }
        int minutes = (int) Math.floor((temp %= HOUR_IN_SECONDS) / MINUTE_IN_SECONDS);
        if (minutes > 0) {
        	buf.append(minutes).append(" minute").append(getSuffix(minutes)).append(" ");
        }
        int seconds = (int) temp % 60;
        if (seconds > 0) {
        	buf.append(seconds).append(" second").append(getSuffix(seconds)).append(" ");
        }
        return buf.toString();
    }

    public static Date parseDate(final String input) {
        if (StringUtils.isBlank(input)) {
            return null;
        }

        int pos = input.indexOf(' ');
        if (pos > 0) {
            return DateUtil.parse(input.substring(0, pos));
        }
        return DateUtil.parse(input);
    }

    public static Date parse(final String input) {
        Date result = null;      
        try {
            result = DateUtil.parse(input, DateUtil.ALL_PATTERNS);
        } catch (ParseException e) {
            LOG.ERROR(DateUtil.class, e, "Failure parsing date: " + input);
        }
        return result;
    }
   
    private static Date parse(final String str, final String[] parsePatterns) 
        throws ParseException {
        return DateUtil.parse(str, parsePatterns, true); // default to lenient
    }
    

    public static Date parse(final String str, String parsePatterns) 
    		throws ParseException {
    	return DateUtil.parse(str, new String[]{parsePatterns}, true); // default to lenient
    }

    private static Date parse(final String str, final String[] parsePatterns, 
        final boolean lenient) throws ParseException {
        if (str == null || parsePatterns == null) {
            throw new IllegalArgumentException("Date and Patterns must not be null");
        }

        SimpleDateFormat parser = null;
        ParsePosition pos = new ParsePosition(0);
        for (int i = 0; i < parsePatterns.length; i++) {
            if (i == 0) {
                parser = new SimpleDateFormat(parsePatterns[0]); //NOPMD
                parser.setLenient(lenient);
            } else {
                parser.applyPattern(parsePatterns[i]);
            }
            pos.setIndex(0);
            Date date = parser.parse(str, pos);
            if (date != null && pos.getIndex() == str.length()) {
                return date;
            }
        }
        throw new ParseException("Unable to parse the date: " + str, -1);
    }
    
    public static boolean isSunday() {
    	Calendar date = Calendar.getInstance();
        if (date.get(Calendar.DAY_OF_WEEK) == Calendar.SUNDAY) {
           return true;
        }
        return false;
    }

	public static Calendar roundUpToClosestHour(Calendar c) {
		if (c==null){
			return null;
		}
		c.set(Calendar.MINUTE, 0);
		c.set(Calendar.SECOND, 0);
		c.set(Calendar.MILLISECOND, 0);
		return c;
		
	}

    public static boolean isMoreThan3Months(String dateString) {
        LocalDate inputDate = LocalDate.parse(dateString);
        LocalDate currentDate = LocalDate.now();

        long monthsBetween = ChronoUnit.MONTHS.between(inputDate, currentDate);
        return monthsBetween > 3;
    }
}
