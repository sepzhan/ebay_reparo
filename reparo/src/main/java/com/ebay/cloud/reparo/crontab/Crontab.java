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

import java.lang.Character;
import java.lang.Class;
import java.lang.reflect.Method;
import java.util.Date;
import java.util.LinkedList;
import java.util.List;
import java.util.ArrayList;
import java.util.SortedSet;
import java.util.TreeSet;
import java.util.regex.Pattern;
import java.util.StringTokenizer;


/**
 * This is the main API controller class that deals with the various crontab
 * entries.
 *
 * @author Mike Dubman
 */
public class Crontab
{
    private static final Crontab s_instance = new Crontab();

    private static final String ALL_VALUES = "*";
    private static final Pattern CRONTAB_SPLITTER = Pattern.compile("\\s");
    static private final int INT_FIELDS = 5;   // # of numeric fields in crontab entry

    /**
     * The thread that manages the crontab entries.  It does so by simply ringing
     * this particular class that a cron is ready to run.
     */
    protected CronDaemon waiter;

    /**
     * The queue waiting for execution.  Sorting in the set is determined
     * by the next execution time.
     */
    protected SortedSet<CrontabEntry> queue = new TreeSet<CrontabEntry>();
    protected List<CrontabEntry> rolist = new ArrayList<CrontabEntry>();

    public static Crontab getInstance() {
        return s_instance;
    }

    /**
     * Construct the Crontab thread
     *
     * @param isDaemon   set to true if the crontab should be a daemon thread
     * @param threadName the name of the thread
     */
    public Crontab(boolean isDaemon, String threadName)
    {
        waiter = new CronDaemon(this, isDaemon, threadName);
        waiter.start();
    }

    /**
     * Default constructor
     */
    public Crontab() {
        this(true, "Crontab");
    }

    /**
     * Add a crontab entry
     * A crontab entry consists of six fields each.  The fields  are
     * separated by spaces and/or tabs. The first five are integer patterns
     * that specify the following:
     *
     *      minute (0-59),
     *      hour (0-23),
     *      day of the month (1-31),
     *      month of the year (1-12),
     *      day of the week (0-6 with 0=Sunday).
     *
     * Each of these patterns may be either an  asterisk (meaning all legal
     * values) or a single number (comma separated lists, ranges and /interval are 
     * not supported except for minutes).  See EXAMPLES.
     *
     * The sixth field of a line comprises the name of a method to invoke and must
     * follow one of the forms:
     *
     *      className.methodName
     *
     * where className  - is the method's fully qualified class name.
     *       methodName - is the simple method name.
     *
     * The declared method signature name must be:
     *
     *      public static void method()
     *
     *              ----------------------------------------
     *
     * This example calls the cleanup method every morning at 3:15 am:
     *
     *      15 3 * * * com.ebay.cloud.reparo.jobs.cronjobs.JobCleanupJob.cleanup
     *
     * This example runs a task every 5 minutes:
     *
     *      *(slash)5 * * * * com.ebay.cloud.reparo.config.Health.check
     *
     * To specify days by only one field, the other field should be set to *.
     * For example:
     *
     *      0 0 * * 1       com.ebay.cloud.reparo.jobs.Cleanup.foo
     *
     * would invoke the method only on Mondays.
     *
     * NOTES:
     *   1) All 6 fields MUST be specified.  Omitting a field is NOT
     *      allowed.
     *   2) Fields are separated from each other with one or more whitespace
     *      characters (a space or a tab).
     *
     * @param cronstr the date/time for the crontab entry to execute (basic only, use CrontabParser for full pattern)
     * @param listener the listener interface
     * @return CrontabEntry representing what was just constructed
     * @throws Exception upon error constructing the CrontabEntry
     */
    public synchronized CrontabEntry addCrontabEntry(final String label, final String line) throws Exception {
        boolean repeat = false;
        int minute = CrontabEntry.TIME_UNUSED;
        int hour = CrontabEntry.TIME_UNUSED;
        int dayOfMonth = CrontabEntry.TIME_UNUSED;
        int month = CrontabEntry.TIME_UNUSED;
        int dayOfWeek = CrontabEntry.TIME_UNUSED;
        StringTokenizer st = new StringTokenizer(line, " \t", true);

        int i;
        for (i = 0; i < INT_FIELDS; i++) {
            // Skip past whitespace and get the next numeric token.
            String numTok = null;
            while (true) {
                numTok = st.nextToken();
                if (!Character.isWhitespace(numTok.charAt(0)))
                    break;
            }

            if (numTok == null)
                break;

            if (i == 0) {
                if (numTok.startsWith("*/")) {
                    repeat = true;
                    numTok = numTok.substring(2);
                }
                minute = parseItem(numTok, 0, 59);
                if (repeat && minute <= 0) {
                    throw new Exception("Cron minute repeater must be of the form */5: " + line);
                }
            } else if (i == 1) {
                hour = parseItem(numTok, 0, 23);
                if (repeat && hour != CrontabEntry.TIME_UNUSED) {
                    throw new Exception("Cron entry has minute repeater, hour must be *: " + line);
                }
            } else if (i == 2) {
                dayOfMonth = parseItem(numTok, 1, 31);
                if (repeat && dayOfMonth != CrontabEntry.TIME_UNUSED) {
                    throw new Exception("Cron entry has minute repeater, dayOfMonth must be *: " + line);
                }
            } else if (i == 3) {
                month = parseItem(numTok, 1, 12);
                if (repeat && month != CrontabEntry.TIME_UNUSED) {
                    throw new Exception("Cron entry has minute repeater, month must be *: " + line);
                }
            } else if (i == 4) {
                dayOfWeek = parseItem(numTok, 0, 6);
                if (repeat && dayOfWeek != CrontabEntry.TIME_UNUSED) {
                    throw new Exception("Cron entry has minute repeater, dayOfWeek must be *: " + line);
                }
            }
        }

        // Make sure exactly 5 integer fields were specified.
        if (i != INT_FIELDS)
            throw new Exception("Cron entries must have elements and a method: " + line);

        String  method=st.nextToken("\t").trim();
        // Separate class name from method name (find last dot).
        int index = method.lastIndexOf(".");
        String className = method.substring(0, index);
        String methodName = method.substring(index+1);
        Class<?> cl = Class.forName(className, false, this.getClass().getClassLoader());
        final Method m = cl.getMethod(methodName, null);
        CrontabListenerI listener = new CrontabListenerI() {
            public void handleCrontabEntry(CrontabEntry entry) {
                try {
                    m.invoke(null, null);
                } catch (Exception e) {
                    LOG.ERROR(this, e, "Failure executing crontab entry: " + line);
                }
            }
        };

        CrontabEntry entry;
        if (repeat) {
            entry = addCrontabEntry(minute, true, listener);
            entry.setLabel(label);
        } else {
            entry = new CrontabEntry(minute, hour, dayOfMonth, month,
                dayOfWeek, CrontabEntry.TIME_UNUSED, label, listener);
            addCrontabEntry(entry);
        }
        LOG.DEBUG(this, "Cron " + label + " registered: " + line);
        return entry;
    }

    /**
     * Add a crontab entry
     *
     * @param cronstr the date/time for the crontab entry to execute (basic only, use CrontabParser for full pattern)
     * @param listener the listener interface
     * @return CrontabEntry representing what was just constructed
     * @throws Exception upon error constructing the CrontabEntry
     */
    public synchronized CrontabEntry addCrontabEntry(String cronstr,
        String label, CrontabListenerI listener) throws Exception
    {
        String[] lists = CRONTAB_SPLITTER.split(cronstr.trim());
        int minute = parseItem(getList(lists, 0), 0, 59);
        int hour = parseItem(getList(lists, 1), 0, 23);
        int dayOfMonth = parseItem(getList(lists, 2), 1, 31);
        int month = parseItem(getList(lists, 3), 1, 12);
        int dayOfWeek = parseItem(getList(lists, 4), 0, 6);

        CrontabEntry entry = new CrontabEntry(minute, hour, dayOfMonth, month,
            dayOfWeek, CrontabEntry.TIME_UNUSED, label, listener);
        addCrontabEntry(entry);
        return entry;
    }

    /**
     * Add a crontab entry
     *
     * @param date     the date for the crontab entry to execute
     * @param listener the listener interface
     * @return CrontabEntry representing what was just constructed
     * @throws Exception upon error constructing the CrontabEntry
     */
    public synchronized CrontabEntry addCrontabEntry(Date date,
                                                     CrontabListenerI listener)
            throws Exception
    {
        CrontabEntry entry = new CrontabEntry(date, listener);
        addCrontabEntry(entry);

        return entry;
    }

    /**
     * Add a crontab entry
     *
     * @param delay        the delay in minutes before executing the crontab
     * @param isRepetitive true if the crontab is repetitive, ie should it execute
     *                     every X many seconds
     * @param listener     the listener to get notified when a crontab executes
     * @return CrontabEntry
     * @throws Exception upon error creating the crontab entry
     */
    public synchronized CrontabEntry addCrontabEntry(int delay,
                                                     boolean isRepetitive,
                                                     CrontabListenerI listener)
            throws Exception
    {
        CrontabEntry entry = new CrontabEntry(delay, isRepetitive, listener);
        addCrontabEntry(entry);

        return entry;
    }

    /**
     * Adds a crontab to execute based upon various Cron-like parameters as
     * numbers
     *
     * @param minute     execute every X minutes
     * @param hour       execute every X hours
     * @param dayOfMonth execute every X days of the month
     * @param month      execute every X days of the month
     * @param dayOfWeek  execute every specified day of the week
     * @param year       execute every X specified years
     * @param listener   the listener to get notified when the crontab's time is
     *                   due
     * @return Crontab Entry
     * @throws Exception upon construction error
     */
    public synchronized CrontabEntry addCrontabEntry(int minute, int hour,
                                                     int dayOfMonth, int month,
                                                     int dayOfWeek, int year,
                                                     CrontabListenerI listener)
            throws Exception
    {
        CrontabEntry entry = new CrontabEntry(minute, hour, dayOfMonth, month,
                                              dayOfWeek, year, listener);
        addCrontabEntry(entry);

        return entry;
    }

    /**
     * Adds a crontab to execute based upon various Cron-like parameters as
     * numbers
     *
     * @param minute     execute every X minutes
     * @param hour       execute every X hours
     * @param dayOfMonth execute every X days of the month
     * @param month      execute every X days of the month
     * @param dayOfWeek  execute every specified day of the week
     * @param year       execute every X specified years
     * @param label      Useful label for possible debugging purposes
     * @param listener   the listener to get notified when the crontab's time is
     *                   due
     * @return Crontab Entry
     * @throws Exception upon construction error
     */
    public synchronized CrontabEntry addCrontabEntry(int minute, int hour,
                                                     int dayOfMonth, int month,
                                                     int dayOfWeek, int year, String label,
                                                     CrontabListenerI listener)
        throws Exception {
        CrontabEntry entry = new CrontabEntry(minute, hour, dayOfMonth, month,
                                              dayOfWeek, year, label, listener);
        addCrontabEntry(entry);

        return entry;
    }

    /**
     * Add a constructed Crontab entry to the Crontab.
     *
     * @param entry the entry to add
     */
    public synchronized void addCrontabEntry(CrontabEntry entry)
        throws Exception {
        //
        // First check for any already existing crontab entries  We have
        // to do it the slow iterative way because comparable is ALWAYS unque 
        // even if it's the same crontab.  We have to rely on equals
        //
        for (CrontabEntry test : queue) {
            if (test.equals(entry)) {
                LOG.INFO(this, "Crontab entry: " + entry +
                               " already exists in crontab.  Skipping");
                return;
            }
        }

        queue.add(entry);
        rolist.add(entry);
        waiter.update(queue.first().alarmTime);
    }

    /**
     * Remove a given crontab entry from the crontab
     *
     * @param entry the entry to remove
     * @return boolean
     */
    public synchronized boolean removeCrontabEntry(CrontabEntry entry) {

        //
        //First check for any already existing crontab entries  We have
        //to do it the slow iterative way because comparable is ALWAYS unque even
        //if it's the same crontab.  We have to rely on equals
        //
        for (CrontabEntry test : queue) {
            if (test.equals(entry)) {
                LOG.INFO(this, "Crontab entry: " + entry +
                               " already exists in crontab.  Skipping");
                queue.remove(test);
                if (queue.size() > 0) {
                    waiter.update((queue.first()).alarmTime);
                }
                return true;
            }
        }

        return false;
    }

    /**
     * Remove all existing crontabs from the crontab entry.
     */
    public synchronized void removeAllCrontabEntries() {
        if (waiter != null) {
            waiter.stop();
        }

        waiter = null;
        queue.clear();
    }

    /**
     * Checks if a given crontab entry is sitting in the queue waiting for execution
     *
     * @param oneEntry a given entry.
     * @return true if the given entry exists in the queue
     */
    public synchronized boolean containsCrontabEntry(CrontabEntry oneEntry) {
        return queue.contains(oneEntry);
    }

    /**
     * Retrieve a list of all items that are part of the queue.
     *
     * @return a List of CrontabEntry objects
     */
    public synchronized List<CrontabEntry> getAllEntries()
    {
        final LinkedList<CrontabEntry> result = new LinkedList<CrontabEntry>();

        for (CrontabEntry e : queue) {
            result.add(e);
        }

        return result;
    }

    public List<CrontabEntry> getEntries() {
        return rolist;
    }

    /**
     * When this is called, we execute the given crontab
     */
    protected synchronized void notifyListeners() {

        // if the queue is empty, there's nothing to do
        if (queue.isEmpty()) {
            return;
        }

        // Removes this alarm and notifies the listener
        CrontabEntry entry = queue.first();
        queue.remove(entry);

        try {
            entry.listener.handleCrontabEntry(entry);
        } catch (Throwable e) {
            LOG.ERROR(this, e, "Error handling crontab entry");
        }
        // Reactivates the alarm if it is repetitive
        if (entry.isRepetitive) {
            entry.updateEntryTime();
            queue.add(entry);
        }

        // Notifies the CronDaemon thread for the next alarm
        if (!queue.isEmpty()) {
            long alarmTime = (queue.first()).alarmTime;

            if (alarmTime - System.currentTimeMillis() < 1000) {
                notifyListeners();
            } else {
                waiter.restart(alarmTime);
            }
        }
    }

    private String getList(String[] lists, int index) {
         if (index < lists.length) {
            return lists[index];
        }
         return ALL_VALUES;
    }

    private int parseItem(String item, int origin, int limit)
        throws Exception {
        if (ALL_VALUES.equals(item)) {
            return CrontabEntry.TIME_UNUSED;
        }

        int i = Integer.parseInt(item);
        if (i < origin) {
            return origin;
        }
        if (i > limit) {
            return limit;
        }

        return i;
    }

}
