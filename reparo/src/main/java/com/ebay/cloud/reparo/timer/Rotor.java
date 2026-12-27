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



/**
 * Class for keeping an array of buckets which can be incremented, added to,
 * set to specific value, and rotated.  Base class for rotating counter types.
 */
class Rotor {
    protected long[] m_bucketArray;
    protected int m_curbucket;
    protected long m_lastRotation;
    protected long m_total;
    protected SimpleCounter m_counter;

    protected Rotor(int buckets) {
        m_bucketArray = new long[buckets];
        m_bucketArray[0] = 0;
        for (int i = 1; i < buckets; i++) {
            m_bucketArray[i] = -1;
        }
        m_curbucket = 0;
        m_lastRotation = (System.currentTimeMillis() / 60000) * 60000L;
        m_counter = new SimpleCounter();
        m_total = 0;
    }

    /**
     * Add one to the current bucket.
     */
    public void increment() {
        m_bucketArray[m_curbucket]++;
    }

    /**
     * Add the specified value to the current bucket.
     *
     * @param value The value to be added.
     */
    public void add(long value) {
        m_bucketArray[m_curbucket] += value;
    }

    /**
     * Set the current bucket to the specified value.
     */
    public void set(long value) {
        m_bucketArray[m_curbucket] = value;
    }

    /**
     * Return the approximate total.  Not guaranteed to be correct due
     * to possible race conditions, this total is designed to be fast
     * rather than 100% accurate.
     */
    public long getTotal() {
        long cur = m_bucketArray[m_curbucket] + m_counter.getValue();
        if (cur > 0) {
            return m_total + m_bucketArray[m_curbucket];
        } else {
            return m_total;
        }
    }

    /**
     * Advance to the next bucket.  Calls rotate with current time as its
     * argument.
     */
    protected void rotate() {
        rotate(System.currentTimeMillis());
    }

    /**
     * Advance to the next bucket.  This operation will also trigger a
     * notification to any simple counters.
     *
     * @param rtime The canonical time of this rotation.
     */
    protected void rotate(long rtime) {
        int newbucket = (m_curbucket + 1) % m_bucketArray.length;
        int oldbucket = m_curbucket;
        long deadvalue = m_bucketArray[newbucket];
        m_bucketArray[newbucket] = 0;
        m_curbucket = newbucket;
        m_total += m_bucketArray[oldbucket];
        m_lastRotation = rtime;
        if (deadvalue >= 0) {
            m_total -= deadvalue;
            long deadvalueDelta = 60000L * m_bucketArray.length;
            m_counter.notifyRotation(rtime - deadvalueDelta, deadvalue);
        }
    }

    /**
     * Returns a List for reporting the values of all buckets.
     *
     * @return A List of DataPoints containing the start time and
     *         value of each bucket.
     */
    public DataSet getDataSet() {
        return getDataSet(false);
    }

    /**
     * Returns a List for reporting the values of all buckets.
     *
     * @param shouldPad If true, the returned DataSet includes zero values
     *                  to pad uninitialized data points.
     * @return A List of DataPoints containing the start time and
     *         value of each bucket.
     */
    public DataSet getDataSet(boolean shouldPad) {
        DataSet retSet = new DataSet(m_bucketArray.length);
        int nextbucket = (m_curbucket + 1) % m_bucketArray.length;
        long dataTime = m_lastRotation - ((m_bucketArray.length - 1) * 60000L);

        for (int i = 0; i < m_bucketArray.length; i++) {
            long theValue = m_bucketArray[(i + nextbucket) % m_bucketArray.length];
            if (theValue >= 0) {
                retSet.add(new DataPoint(dataTime, theValue));
            } else if (shouldPad) {
                retSet.add(new DataPoint(dataTime, 0));
            }
            dataTime += 60000;
        }
        return retSet;
    }
    
    /**
     * get current bucket count value
     * @return
     */
    public long getCurrentBucketCount(){
    	return m_bucketArray[m_curbucket];
    }
    
    /**
     * get pervious bucket count value
     * @return
     */
    public long getPreviousBucketCount(){
    	int previousBucket = m_curbucket > 0 ? m_curbucket - 1: m_bucketArray.length -1;
    	return m_bucketArray[previousBucket];
    }

}
