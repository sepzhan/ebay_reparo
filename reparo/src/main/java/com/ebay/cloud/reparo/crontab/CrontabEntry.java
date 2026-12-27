/* ====================================================================
 * The Jcorporate Apache Style Software License, Version 1.2 05-07-2002
 *
 * Copyright (c) 1995-2002 Jcorporate Ltd. All rights reserved.
 *
 * Redistribution and use in source and binary forms, with or without
 * modification, are permitted provided that the following conditions
 * are met:
 *
 * 1. Redistributions of source code must retain the above copyright
 *    notice, this list of conditions and the following disclaimer.
 *
 * 2. Redistributions in binary form must reproduce the above copyright
 *    notice, this list of conditions and the following disclaimer in
 *    the documentation and/or other materials provided with the
 *    distribution.
 *
 * 3. The end-user documentation included with the redistribution,
 *    if any, must include the following acknowledgment:
 *       "This product includes software developed by Jcorporate Ltd.
 *        (http://www.jcorporate.com/)."
 *    Alternately, this acknowledgment may appear in the software itself,
 *    if and wherever such third-party acknowledgments normally appear.
 *
 * 4. "Jcorporate" and product names such as "Expresso" must
 *    not be used to endorse or promote products derived from this
 *    software without prior written permission. For written permission,
 *    please contact info@jcorporate.com.
 *
 * 5. Products derived from this software may not be called "Expresso",
 *    or other Jcorporate product names; nor may "Expresso" or other
 *    Jcorporate product names appear in their name, without prior
 *    written permission of Jcorporate Ltd.
 *
 * 6. No product derived from this software may compete in the same
 *    market space, i.e. framework, without prior written permission
 *    of Jcorporate Ltd. For written permission, please contact
 *    partners@jcorporate.com.
 *
 * THIS SOFTWARE IS PROVIDED ``AS IS'' AND ANY EXPRESSED OR IMPLIED
 * WARRANTIES, INCLUDING, BUT NOT LIMITED TO, THE IMPLIED WARRANTIES
 * OF MERCHANTABILITY AND FITNESS FOR A PARTICULAR PURPOSE ARE
 * DISCLAIMED.  IN NO EVENT SHALL JCORPORATE LTD OR ITS CONTRIBUTORS
 * BE LIABLE FOR ANY DIRECT, INDIRECT, INCIDENTAL, SPECIAL,
 * EXEMPLARY, OR CONSEQUENTIAL DAMAGES (INCLUDING, BUT NOT LIMITED
 * TO, PROCUREMENT OF SUBSTITUTE GOODS OR SERVICES; LOSS OF
 * USE, DATA, OR PROFITS; OR BUSINESS INTERRUPTION) HOWEVER CAUSED AND
 * ON ANY THEORY OF LIABILITY, WHETHER IN CONTRACT, STRICT LIABILITY,
 * OR TORT (INCLUDING NEGLIGENCE OR OTHERWISE) ARISING IN ANY WAY OUT
 * OF THE USE OF THIS SOFTWARE, EVEN IF ADVISED OF THE POSSIBILITY OF
 * SUCH DAMAGE.
 * ====================================================================
 *
 * This software consists of voluntary contributions made by many
 * individuals on behalf of the Jcorporate Ltd. Contributions back
 * to the project(s) are encouraged when you make modifications.
 * Please send them to support@jcorporate.com. For more information
 * on Jcorporate Ltd. and its products, please see
 * <http://www.jcorporate.com/>.
 *
 * Portions of this software are based upon other open source
 * products and are subject to their respective licenses.
 */
package com.ebay.cloud.reparo.crontab;

import com.ebay.cloud.reparo.util.LOG;

import java.util.Calendar;
import java.util.Date;


/**
 * CrontabEntry represents a repeatable 'action' that can take place at a given
 * date and time.
 * <p/>
 * <p/>
 * A crontab entry's sort order creates differences between Comparable and
 * equals(). the objects are compared by the execution time.  They are tested
 * for equality by testing time AND the listeners
 * </p>
 *
 * @author Mike Dubman
 */
public final class CrontabEntry implements Comparable<Object>
{

    /**
     * Constant that represents a 'time' value that is unused.
     */
    public static final int TIME_UNUSED = -1;
    private static final int PRIME = 31;

    /**
     *
     */
    private static long globalCounter = 0;

    /**
     *
     */
    protected static final Object counterLock = new Object();

    /**
     * The listener of the crontab
     */
    protected transient CrontabListenerI listener;

    /**
     * Label for the crontab
     */
    protected String label = "";

    /**
     * Is the crontab a 'relative' time?
     */
    protected boolean isRelative;

    /**
     * Is the crontab a repetitive job
     */
    protected boolean isRepetitive;

    /**
     * day of month for the crontab
     */
    protected int dayOfMonth = TIME_UNUSED;

    /**
     * day of week for the crontab
     */
    protected int dayOfWeek = TIME_UNUSED;

    /**
     * Hours for the crontab
     */
    protected int hour = TIME_UNUSED;

    /**
     * The minutes for the crontab
     */
    protected int minute = TIME_UNUSED;

    /**
     * month for the crontab
     */
    protected int month = TIME_UNUSED;

    /**
     * year for the crontab
     */
    protected int year = TIME_UNUSED;

    /**
     * When is the next time for the alarm
     */
    protected long alarmTime;

    /**
     * Unique id for sorting.
     */
    protected long counterValue;

    /**
     * Constructs a Crontab Entry class.
     *
     * @param date     The date to execute the crontab listener
     * @param listener The class to execute when the alarm 'rings'
     * @throws Exception upon error
     */
    public CrontabEntry(Date date, CrontabListenerI listener)
        throws Exception
    {
        this.listener = listener;

        setCounterValue();

        Calendar alarm = Calendar.getInstance();
        alarm.setTime(date);
        minute = alarm.get(Calendar.MINUTE);
        hour = alarm.get(Calendar.HOUR_OF_DAY);
        dayOfMonth = alarm.get(Calendar.DAY_OF_MONTH);
        month = alarm.get(Calendar.MONTH);
        year = alarm.get(Calendar.YEAR);
        isRepetitive = false;
        isRelative = false;
        alarmTime = date.getTime();
        checkEntryTime();

        LOG.DEBUG(this, "Constructed new crontab entry: " + this.toString());
    }

    /**
     * Construct a new crontab entry with a given delay
     *
     * @param delay        the job until the number of minutes in the next hour
     * @param isRepetitive set if the job should be executed every X amount of
     *                     time
     * @param listener     the interface to notify when the cron 'rings'
     * @throws IllegalArgumentException if the delay is less than 1
     */
    public CrontabEntry(int delay, boolean isRepetitive, CrontabListenerI listener)
    {
        if (delay < 1)
        {
            throw new IllegalArgumentException("Parameter delay must be >= 1");
        }

        setCounterValue();

        minute = delay;
        this.listener = listener;
        this.isRepetitive = isRepetitive;

        isRelative = true;
        updateEntryTime();
    }

    /**
     * Construct a Crontab entry.
     *
     * @param minute     Minute of the hour to execute
     * @param hour       Hour of the day to execute
     * @param dayOfMonth The day of the month to execute
     * @param month      The month of the year to execute
     * @param dayOfWeek  The day of the week to execute
     * @param year       to execute OR TIME_UNUSED if this is a repetative crontab
     *                   entry
     * @param listener   The class that gets called when the crontab 'rings'
     * @throws Exception upon error
     */
    public CrontabEntry(int minute, int hour, int dayOfMonth, int month,
                        int dayOfWeek, int year, CrontabListenerI listener)
        throws Exception
    {
        setCounterValue();

        this.minute = minute;
        this.hour = hour;
        this.dayOfMonth = dayOfMonth;
        this.month = month;
        this.dayOfWeek = dayOfWeek;
        this.year = year;
        this.listener = listener;
        this.label = "Unlabelled Crontab Entry";
        isRepetitive = (year == TIME_UNUSED);
        isRelative = false;
        updateEntryTime();
        checkEntryTime();

        LOG.DEBUG(this, "Constructed new crontab entry: " + this.toString());
    }

    /**
     * Construct a Crontab entry.
     *
     * @param minute     Minute of the hour to execute
     * @param hour       Hour of the day to execute
     * @param dayOfMonth The day of the month to execute
     * @param month      The month of the year to execute
     * @param dayOfWeek  The day of the week to execute
     * @param year       to execute OR TIME_UNUSED if this is a repetative crontab
     *                   entry
     * @param jobLabel   - The label of the crontab entry.
     * @param listener   The class that gets called when the crontab 'rings'
     * @throws Exception upon error
     */
    public CrontabEntry(int minute, int hour, int dayOfMonth, int month,
                        int dayOfWeek, int year, String jobLabel, CrontabListenerI listener)
        throws Exception
    {
        setCounterValue();
        this.minute = minute;
        this.hour = hour;
        this.dayOfMonth = dayOfMonth;
        this.month = month;
        this.dayOfWeek = dayOfWeek;
        this.year = year;
        this.listener = listener;
        this.label = jobLabel;
        isRepetitive = (year == TIME_UNUSED);
        isRelative = false;
        updateEntryTime();
        checkEntryTime();

        LOG.DEBUG(this, "Constructed new crontab entry: " + this.toString());
    }

    /**
     * Get the alarm time in system time.
     *
     * @return long integer.
     */
    public long getAlarmTime()
    {
        return alarmTime;
    }

    /**
     * Retrieve an incrementing id value unique across crontab instances
     *
     * @return long value.
     */
    public long getCounter()
    {
        return this.counterValue;
    }

    /**
     * Retrieve the day of month setting
     *
     * @return integer
     */
    public int getDayOfMonth()
    {
        return dayOfMonth;
    }

    /**
     * Return day of week setting
     *
     * @return integer
     */
    public int getDayOfWeek()
    {
        return dayOfWeek;
    }

    /**
     * Retrieve hour setting
     *
     * @return integer
     */
    public int getHour()
    {
        return hour;
    }

    /**
     * Return isRelative value
     *
     * @return boolean
     */
    public boolean isIsRelative()
    {
        return isRelative;
    }

    /**
     * Retrieve the isRepetitive value
     *
     * @return boolean
     */
    public boolean isIsRepetitive()
    {
        return isRepetitive;
    }

    /**
     * Retrieve the label of the entry
     *
     * @return java.lang.String
     */
    public String getLabel()
    {
        return label;
    }
    public void setLabel(String label)
    {
        this.label = label;
    }

    /**
     * Retrieve the listener for the crontab.
     *
     * @return
     */
    public CrontabListenerI getListener()
    {
        return this.listener;
    }

    /**
     * Retrieve the minutes of the entry
     *
     * @return integer
     */
    public int getMinute()
    {
        return minute;
    }

    /**
     * Return the month value of the entry
     *
     * @return integer
     */
    public int getMonth()
    {
        return month;
    }

    /**
     * Return the year value of the entry
     *
     * @return integer
     */
    public int getYear()
    {
        return year;
    }

    /**
     * Standard comparison operator.  Checks against the alarm entry time.
     * <p/>
     * <p/>
     * compareTo and equals behave differently.  compareTo only sorts by alarm
     * time.  Equals checks alarm times and listeners
     * </p>
     *
     * @param obj The object to compare against.
     * @return integer as per standard Object.compareTo values
     * @see java.lang.Comparable#compareTo
     */
    public synchronized int compareTo(Object obj)
    {
        CrontabEntry entry = (CrontabEntry) obj;

        if (alarmTime < entry.alarmTime) {
            return -1;
        } else if (alarmTime > entry.alarmTime) {
            return 1;
        } else {
            return (Long.valueOf(counterValue)).compareTo(entry.counterValue);
        }
    }

    /**
     * Returns true if the two alarm times of the comparing crontab entries are
     * equal.
     *
     * @param entry The CrontabEntry to compare against.
     * @return true if the two objects are equal
     */
    @Override
    public synchronized boolean equals(Object obj) {
        try {
            if (obj == null) {
                return false;
            }
            CrontabEntry entry = (CrontabEntry)obj;
            if ((alarmTime == entry.alarmTime) && (listener == entry.listener)) {
                return true;
            }
        } catch (ClassCastException cce) {
            LOG.ERROR(this, cce, "Class cast exception comparing objects");
        }

        return false;
    }

    @Override
    public int hashCode() {
        return PRIME + Long.valueOf(alarmTime).hashCode() + label.hashCode();
    }

    /**
     * Returns the class as a string.  Useful for debugging purposes
     *
     * @return a String representing this class.
     */
    public synchronized String toString()
    {
        if (year != TIME_UNUSED)
        {
            return "Cron Entry at " + new Date(alarmTime);
        }

        StringBuffer sb = new StringBuffer("CronTabEntry params");
        sb.append(" minute=");
        sb.append(minute);
        sb.append(" hour=");
        sb.append(hour);
        sb.append(" dayOfMonth=");
        sb.append(dayOfMonth);
        sb.append(" month=");
        sb.append(month);
        sb.append(" dayOfWeek=");
        sb.append(dayOfWeek);
        sb.append(" (" + (isRepetitive ? "next repeating" : "one-time"));
        sb.append(" alarm=").append(new Date(alarmTime)).append(")");

        return sb.toString();
    }

    /**
     * Set the new/latest time.  For example, if it's a repeatable and the last
     * alarm time is passed, then we calculate the next one.
     */
    public synchronized void updateEntryTime()
    {
        if (isRelative)
        {
            alarmTime = System.currentTimeMillis() + (minute * 60000L);

            return;
        }

        Calendar now = Calendar.getInstance();
        Calendar alarm = (Calendar) now.clone();

        if (year > TIME_UNUSED)
        {
            alarm.set(Calendar.YEAR, year);
        }

        if (month > TIME_UNUSED)
        {
            alarm.set(Calendar.MONTH, month);
        }

        if (hour > TIME_UNUSED)
        {
            alarm.set(Calendar.HOUR_OF_DAY, hour);
        }

        if (minute > TIME_UNUSED)
        {
            alarm.set(Calendar.MINUTE, minute);
        }

        alarm.set(Calendar.SECOND, 0);

        //Now roll as necessary to make it the next proper execution time.
        adjustExecutionTime(now, alarm);

        alarmTime = alarm.getTime().getTime();
    }

    /**
     * Sets the counter so that order is guaranteed
     */
    protected void setCounterValue()
    {
        //
        //We use an incremental counter to guarantee execution in the order
        //of the original queue if times are equal
        //
        synchronized (counterLock)
        {
            counterValue = globalCounter;
            globalCounter++;
        }
    }

    /**
     * Adjusts the execution time so that the next execution time is proper
     * ie.. all cron rules should be followed and the next cron execution
     * should be greater than now.
     *
     * @param now   'now' calendar instance
     * @param alarm the next instance that the calendar should execute.
     */
    protected synchronized void adjustExecutionTime(Calendar now, Calendar alarm)
    {
        // for every minute alarm
        if (minute == TIME_UNUSED)
        {
            // Increments hour if now >= alarm (for every x minutes alarms)
            if ((hour > TIME_UNUSED && now.get(Calendar.HOUR_OF_DAY) != hour) ||
                (dayOfMonth > TIME_UNUSED && now.get(Calendar.DAY_OF_MONTH) != dayOfMonth) ||
                (dayOfWeek > TIME_UNUSED && now.get(Calendar.DAY_OF_WEEK) != dayOfWeek))
            {
                // if we specify a hour and it's not that hour, or doing a dayOfMonth or dayOfWeek and it's not that day, 
                // we want to set the minute to 0
                alarm.set(Calendar.MINUTE, 0);
            } else if ((hour <= TIME_UNUSED) && (now.get(Calendar.MINUTE) >= minute))
            {
                // if we're not looking at the hour, we need to rollover to next hour if it's :59
                alarm.add(Calendar.MINUTE, 1);
            } else if ((hour > TIME_UNUSED) && (now.get(Calendar.MINUTE) >= minute) && (now.get(Calendar.MINUTE) == 59))
            {
                // if we have a specific hour and it's the 59th minute, we need to roll the minute and day
                alarm.roll(Calendar.MINUTE, true);
                alarm.roll(Calendar.DAY_OF_YEAR, true);
            } else if (now.get(Calendar.MINUTE) >= minute)
            {
                // otherwise, increase minute (without increasing hour)
                alarm.roll(Calendar.MINUTE, true);
            }
        }

        //For every hour alarm
        if (minute != TIME_UNUSED && hour == TIME_UNUSED)
        {
            // Increments hour if now >= alarm (for every x minutes alarms)
            if ((dayOfMonth > TIME_UNUSED && now.get(Calendar.DAY_OF_MONTH) != dayOfMonth) ||
                (dayOfWeek > TIME_UNUSED && now.get(Calendar.DAY_OF_WEEK) != dayOfWeek))
            {
                // if we're doing a dayOfMonth or dayOfWeek and it's not that day, we want to set the hour to midnight
                alarm.set(Calendar.HOUR_OF_DAY, 0);
            } else
            if ((dayOfMonth <= TIME_UNUSED) && (dayOfWeek <= TIME_UNUSED) && (now.get(Calendar.MINUTE) >= minute))
            {
                // if we're not looking at the day, we need to rollover to tomorrow if it's 23:00
                alarm.add(Calendar.HOUR_OF_DAY, 1);
            } else if (now.get(Calendar.MINUTE) >= minute)
            {
                // otherwise, increase hour (without increasing day)
                alarm.roll(Calendar.HOUR_OF_DAY, true);
            }
        }

        // Increments hour if now >= alarm (for every x hours alarms)
        //        if (hour > TIME_UNUSED && minute > TIME_UNUSED) {
        //            if (now.get(Calendar.MINUTE) >= minute) //hour not increased during job
        //                alarm.add(Calendar.HOUR_OF_DAY, -hour);
        //            else
        //                alarm.add(Calendar.HOUR_OF_DAY, hour - 1);//assume hour increased with one
        //        }

        // Incrementes dayOfYear if now >= alarm (for every x days alarms)
//        if ((dayOfMonth <= TIME_UNUSED) && (dayOfWeek <= TIME_UNUSED) &&
//                (hour > TIME_UNUSED) && (minute > TIME_UNUSED) &&
//                ((now.get(Calendar.HOUR_OF_DAY) > hour) ||
//                ((now.get(Calendar.HOUR_OF_DAY) == hour) &&
//                (now.get(Calendar.MINUTE) >= minute)))) {
//            alarm.roll(Calendar.DAY_OF_YEAR, true);
//        }

        if ((dayOfMonth <= TIME_UNUSED) && (dayOfWeek <= TIME_UNUSED) &&
            (((hour > TIME_UNUSED) && now.get(Calendar.HOUR_OF_DAY) > hour) ||
             ((minute > TIME_UNUSED) && (now.get(Calendar.HOUR_OF_DAY) == hour) &&
              (now.get(Calendar.MINUTE) >= minute))))
        {
            alarm.roll(Calendar.DAY_OF_YEAR, true);
        }

        // Incrementes year if now >= alarm (for monthly or yearly alarms)
        if ((month != TIME_UNUSED) && (year == TIME_UNUSED) &&
            ((now.get(Calendar.MONTH) > month) ||
             ((now.get(Calendar.MONTH) == month) &&
              ((now.get(Calendar.DAY_OF_MONTH) > dayOfMonth) ||
               ((now.get(Calendar.DAY_OF_MONTH) == dayOfMonth) &&
                ((now.get(Calendar.HOUR_OF_DAY) > hour) ||
                 ((now.get(Calendar.HOUR_OF_DAY) == hour) &&
                  (now.get(Calendar.MINUTE) >= minute))))))))
        {
            alarm.add(Calendar.YEAR, 1);
        }

        if (dayOfWeek != TIME_UNUSED)
        { // Weekly alarms

            int deltaOfDay = (7 + (dayOfWeek - now.get(Calendar.DAY_OF_WEEK))) % 7;

            if (deltaOfDay != 0)
            {
                alarm.add(Calendar.DAY_OF_YEAR, deltaOfDay);
            } else if ((now.get(Calendar.HOUR_OF_DAY) > hour) ||
                       ((now.get(Calendar.HOUR_OF_DAY) == hour) &&
                        (now.get(Calendar.MINUTE) >= minute)))
            { // Incrementes week if now >= alarm
                alarm.add(Calendar.WEEK_OF_YEAR, 1);
            }
        } else if (dayOfMonth != TIME_UNUSED)
        { // Monthly alarms
            alarm.set(Calendar.DAY_OF_MONTH, dayOfMonth);

            // Incrementes month if now >= alarm (for weekly alarms)
            if ((month == TIME_UNUSED) &&
                ((now.get(Calendar.DAY_OF_MONTH) > dayOfMonth) ||
                 ((now.get(Calendar.DAY_OF_MONTH) == dayOfMonth) &&
                  ((now.get(Calendar.HOUR_OF_DAY) > hour) ||
                   ((now.get(Calendar.HOUR_OF_DAY) == hour) &&
                    (now.get(Calendar.MINUTE) >= minute))))))
            {
                alarm.roll(Calendar.MONTH, true);
            }
        }

        // If everything has been accounted for and we're off, it's Dec 31
        // and we have to accomodate a daily repeater by rolling the year.
        if ((dayOfMonth == TIME_UNUSED) &&
            (dayOfWeek == TIME_UNUSED) &&
            (month == TIME_UNUSED) && 
            (year == TIME_UNUSED) &&
            (alarm.getTime().getTime() - System.currentTimeMillis() < 5000))
        {
            alarm.add(Calendar.YEAR, 1);
            LOG.INFO(this, "Adjusting year to accomodate rolling alarms: " + 
                alarm.getTime());
        }
    }

    /**
     * Checks the entry time.
     *
     * @throws Exception if delay is less than 1 second.
     */
    void checkEntryTime() throws Exception
    {
        long delay = alarmTime - System.currentTimeMillis();

        if (delay <= 1000)
        {
            throw new Exception("Cron entries can't be less than one second.");
        }
    }
}
