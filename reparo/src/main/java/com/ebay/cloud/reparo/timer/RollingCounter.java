package com.ebay.cloud.reparo.timer;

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

import java.util.ArrayList;
import java.util.Collections;
import java.util.Enumeration;
import java.util.Hashtable;
import java.util.List;

/**
 * A counter class for maintaining a bucket-style series of counters
 * representing various time intervals.  Manages all counters via
 * <code>getCounter</code> methods.
 */
public class RollingCounter {
    private static final Hashtable<String, RollingCounter> g_counters = new Hashtable<String, RollingCounter>();

    public static final int CAPACITY = 7*24*60;     /* 7 days rolling by minute */

    private Rotor m_rotor = null;
    private String m_name = null;
    private String m_desc = null;
    private boolean m_shouldAverage = false;
    
    private List<RollingCounterListener> listeners ;

    /**
     * Creates a RollingCounter with the configured defaults.
     *
     * @param name The name the counter can be recalled by.
     * @param desc Description displayed on the admin page.
     */
    protected RollingCounter(String name, String desc, boolean shouldAverage) {
        m_name = name;
        m_desc = desc;
        m_shouldAverage = shouldAverage;
        m_rotor = new Rotor(CAPACITY);
    }
    
    /**
     * Creates a RollingCounter with the custom capacity.
     * @param name
     * @param desc
     * @param capacity
     */
    protected RollingCounter(String name, String desc, Integer capacity) {
        m_name = name;
        m_desc = desc;
        m_shouldAverage = false;
        m_rotor = new Rotor(capacity);
    }
    

    /**
     * Gets a counter by name.  Throws an exception if the counter does
     * not exist.
     *
     * @param s The name of the requested counter.
     * @return The counter requested, if it already exists.
     * @throws Exception If the counter does not exist.
     */
    public static RollingCounter getCounter(String s) throws Exception {
        RollingCounter rc = g_counters.get(s);
        if (rc == null) {
            throw new Exception("No such counter " + s);
        }

        return rc;
    }

    /**
     * Gets a counter by name.  Creates the counter with the specified
     * description if the counter does not already exist.
     */
    public static RollingCounter getCounter(String s, String desc, boolean shouldAverage) {
        RollingCounter rc;

        synchronized (g_counters) {
            rc = g_counters.get(s);
            if (rc == null) {
                rc = new RollingCounter(s, desc, shouldAverage);
                g_counters.put(s, rc);
            }
        }

        return rc;
    }
    
    /**
     * 
     * @param s
     * @param desc
     * @param capacity
     * @return
     */
    public static RollingCounter getCounter(String s,String desc,Integer capacity){
    	RollingCounter rc;
        synchronized (g_counters) {
            rc = g_counters.get(s);
            if (rc == null) {
                rc = new RollingCounter(s, desc, capacity);
                g_counters.put(s, rc);
            }
        }

        return rc;
    }

    /**
     * Returns an iterator of all counters, sorted by name.
     */
    public static List<String> getAllCounterNames() {
        Enumeration<String> e = g_counters.keys();
        ArrayList<String> al = new ArrayList<String>(g_counters.size());

        while (e.hasMoreElements()) {
            al.add(e.nextElement());
        }

        Collections.sort(al);

        return al;
    }

    /**
     * Returns the name of this counter, used internally to store and retrieve
     * the counter.
     */
    public String getName() {
        return m_name;
    }

    /**
     * Returns the description of the counter.
     */
    public String getDescription() {
        return m_desc;
    }

    public boolean shouldAverage() {
        return m_shouldAverage;
    }

    public void increment() {
        m_rotor.increment();
    }

    public void add(int value) {
        m_rotor.add(value);
    }

    public void set(long value) {
        m_rotor.set(value);
    }

    public static void rotateAllCounters() {
        Enumeration<RollingCounter> e = g_counters.elements();
        while (e.hasMoreElements()) {
            (e.nextElement()).rotate();
        }
    }

    public void rotate() {
    	if(null != listeners){
    		for(RollingCounterListener listener : listeners){
    			listener.process();
    		}
    	}
        m_rotor.rotate();
    }

    public DataSet getDataSet() {
        return m_rotor.getDataSet(false);
    }

    public long getTotal() {
        return m_rotor.getTotal();
    }
    
    public Rotor getRotor(){
    	return m_rotor;
    }
    
    public void addListener(RollingCounterListener listener){
    	if(null == listeners){
    		listeners = new ArrayList<>();;
    	}
    	listeners.add(listener);
    }
}
