package com.ebay.cloud.reparo.timer;

import com.ebay.cloud.reparo.util.LOG;

/*
 * Licensed to the Apache Software Foundation (ASF) under one
 * or more contributor license agreements.  See the NOTICE file
 * distributed with this work for additional information
 * regarding copyright ownership.  The ASF licenses this file
 * to you under the Apache License, Version 2.0 (the
 * "License"); you may not use this file except in compliance
 * with the License.  You may obtain a copy of the License at
 *
 * http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing,
 * software distributed under the License is distributed on an
 * "AS IS" BASIS, WITHOUT WARRANTIES OR CONDITIONS OF ANY
 * KIND, either express or implied.  See the License for the
 * specific language governing permissions and limitations
 * under the License.
 */

import java.util.List;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Enumeration;
import java.util.Hashtable;

/**
 * A timer class for maintaining a bucket-style series of counters
 * representing various time intervals.  Manages all counters via
 * <code>getTimer</code> methods.
 */
public class RollingTimer {

    private static final Hashtable<String, RollingCounter> g_timers = new Hashtable<String, RollingCounter>();
    private static final Hashtable<String, RollingCounter> g_counters = new Hashtable<String, RollingCounter>();

    private RollingCounter m_counter;
    private RollingCounter m_timer;
    private long m_startTime;
    private long m_stopTime;
    private int m_delta;
    private boolean m_isStarted = false;

    /**
     * Creates a RollingTimer with the configured defaults.
     */
    protected RollingTimer(RollingCounter timer, RollingCounter counter) {
        m_delta = 0;
        m_timer = timer;
        m_counter = counter;
    }

    /**
     * Makes a copy of this timer.  Useful if you want to keep a global
     * timer around, and just make copies of it instead of re-fetching
     * a copy for each thread, which involves Hashtable lookups.
     */
    public RollingTimer copy() {
        RollingTimer theCopy = new RollingTimer(m_timer, m_counter);
        theCopy.m_startTime = theCopy.m_stopTime = theCopy.m_delta = 0;
        theCopy.m_isStarted = false;

        return theCopy;
    }

    /**
     * Gets a timer by name.  Throws an exception if the counter does
     * not exist.
     *
     * @param s The name of the requested counter.
     * @return The counter requested, if it already exists.
     * @throws Exception If the counter does not exist.
     */
    public static RollingTimer getTimer(String s) throws Exception {
        RollingCounter counter = g_counters.get(s);
        RollingCounter timer = g_timers.get(s);

        if (counter == null || timer == null) {
            throw new Exception("No such timer: " + s);
        }

        return new RollingTimer(timer, counter);
    }

    /**
     * Gets a counter by name.  Creates the counter with the specified
     * description if the counter does not already exist.
     */
    public static RollingTimer getTimer(String s, String desc) {
        RollingCounter counter;
        synchronized (g_counters) {
            counter = g_counters.get(s);
            if (counter == null) {
                counter = new RollingCounter(s, desc, false);
                g_counters.put(s, counter);
            }
        }

        RollingCounter timer;

        synchronized (g_timers) {
            timer = g_timers.get(s);
            if (timer == null) {
                timer = new RollingCounter(s, desc, false);
                g_timers.put(s, timer);
            }
        }

        return new RollingTimer(timer, counter);
    }

    public String getName() {
        return m_timer.getName();
    }

    public String getDescription() {
        return m_timer.getDescription();
    }

    public RollingCounter getCounter() {
        return m_counter;
    }

    public DataSet getDataSet() {
        DataSet dstimer = m_timer.getDataSet();
        DataSet dscounter = m_counter.getDataSet();

        return dstimer.divideBy(dscounter);
    }

    /**
     * Returns the names of all known timers.
     */
    public static List<String> getAllTimerNames() {
        Enumeration<String> e = g_timers.keys();
        ArrayList<String> al = new ArrayList<String>(g_timers.size());

        while (e.hasMoreElements()) {
            al.add(e.nextElement());
        }

        Collections.sort(al);

        return al;
    }

    /**
     * Returns the average of all sample times, in milliseconds.
     *
     * @return Average of all sample times, in milliseconds.
     */
    public long getAverage() {
        if (m_counter.getTotal() == 0) {
            return 0;
        } else {
            return m_timer.getTotal() / m_counter.getTotal();
        }
    }

    /**
     * Returns the total number of events that this timer has recorded.
     *
     * @return total number of events that this timer has recorded.
     */
    public long getNumSamples() {
        return m_counter.getTotal();
    }

    public void start() {
        m_startTime = System.currentTimeMillis();
        m_isStarted = true;
    }

    public int stop() {
        if (m_isStarted) {
            m_stopTime = System.currentTimeMillis();
            m_delta = (int) (m_stopTime - m_startTime);
            m_timer.add(m_delta);
            m_counter.increment();
            m_isStarted = false;
        } else {
            LOG.WARN(this, "RollingTimer never started or already stopped: " + 
                m_timer.getName());
        }

        return m_delta;
    }

    public String toString() {
        int delta;

        if (m_isStarted) {
            delta = (int) (System.currentTimeMillis() - m_startTime);
        } else {
            delta = m_delta;  // zero if it never started
        }

        StringBuffer str = new StringBuffer(m_timer.getName());
        str.append("=");

        if (delta < 1000) {
            str.append(Integer.toString(delta));
            str.append("ms");
        } else {
            str.append(Float.toString(delta / (float) 1000));
            str.append("s");
        }

        return str.toString();
    }

    protected synchronized void rotate() {
        m_timer.rotate();
        m_counter.rotate();
    }

    public static void rotateAllTimers() {
        Enumeration<String> e = g_timers.keys();

        while (e.hasMoreElements()) {
            String s = e.nextElement();
            try {
                RollingTimer rt = getTimer(s);
                rt.rotate();
            } catch (Exception ignored) {
                //ignore
            }
        }
    }
}
