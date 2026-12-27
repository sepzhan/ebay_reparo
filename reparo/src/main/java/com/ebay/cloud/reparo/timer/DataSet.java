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
import java.util.Iterator;

/**
 * Encapsulates a list of DataPoint objects, and provides information
 * about the set.
 */
public class DataSet
{
    private final static int BY_MINUTE = 1;
    private final static int BY_HOUR = 2;

    private ArrayList<DataPoint> m_datapoints = null;
    long m_max = 0;
    long m_min = 0;
    int m_capacity;

    /**
     * Create a DataSet with the specified minimum capacity.
     *
     * @param capacity The number of <code>DataPoint</code> objects
     *                 expected to be held by this <code>DataSet</code>.
     */
    public DataSet(int capacity) {
        m_capacity = capacity;
        m_datapoints = new ArrayList<DataPoint>(capacity);
    }

    /**
     * Adds the specified <code>DataPoint</code> to the end of the list
     * of <code>DataPoint</code> objects.
     */
    public void add(DataPoint dp) {
        if (m_datapoints.size() == 0) {
            m_max = m_min = dp.getY();
        } else {
            long yval = dp.getY();
            if (yval > m_max)
                m_max = yval;
            else if (yval < m_min)
                m_min = yval;
        }
        m_datapoints.add(dp);
    }

    /**
     * Adds the specified <code>DataSet</code> after the current list of
     * <code>DataPoint</code> objects.
     */
    public void add(DataSet ds) {
        if (m_datapoints.size() == 0) {
            m_max = ds.getMax();
            m_min = ds.getMin();
        } else {
            if (ds.getMax() > m_max)
                m_max = ds.getMax();

            if (ds.getMin() < m_min)
                m_min = ds.getMin();
        }

        m_datapoints.addAll(ds.m_datapoints);
    }

    /**
     * Returns the maximum Y value of all <code>DataPoint</code> objects
     * in this <code>DataSet</code>.
     */
    public long getMax() {
        return m_max;
    }

    /**
     * Returns the minimum Y value of all <code>DataPoint</code> objects
     * in this <code>DataSet</code>.
     */
    public long getMin() {
        return m_min;
    }

    /**
     * Returns an iterator over the set of <code>DataPoint</code> objects.
     */
    public Iterator<DataPoint> getDataPoints() {
        return m_datapoints.iterator();
    }

    /**
     * Increase the internal <code>ArrayList</code> to handle the minimum
     * specified as an argument.
     *
     * @param minCapacity The minimum number of <code>DataPoint</code>
     *                    objects this <code>DataSet</code> should be
     *                    prepared to handle.
     */
    protected void ensureCapacity(int minCapacity) {
        m_datapoints.ensureCapacity(minCapacity);
    }

    /**
     * Returns the number of <code>DataPoint</code> objects contained in
     * this <code>DataSet</code>.
     */
    public int size() {
        return m_datapoints.size();
    }

    /**
     * Utility function to normalize all datapoints in the DataSet to the
     * same interval.  
     *
     * @param period The period for the result set (BY_MINUTE | BY_HOUR).
     * @param average  True if we should average the results to per-minute
     *                 values.
     * @return The normalized DataSet.
     */
    public DataSet normalize(int period, boolean average) {
        int interval = 1;
        DataSet retSet;
        if (period == BY_MINUTE) {
            retSet = new DataSet(60);
            int last = this.size();
            int first = Math.max(0, last - 60);
            for (int i = first; i < last; i++) {
                retSet.add(m_datapoints.get(i));
            }
            return retSet;
        } else /* BY_HOUR */ {
            interval = 60;
            retSet = new DataSet(7*24);
        }

        int count = 0;
        long curX;
        long yval = 0;
        long intervalStart = 0;

        Iterator<DataPoint> i = getDataPoints();
        while (i.hasNext()) {
            DataPoint dp = i.next();
            curX = dp.getX();

            if (intervalStart == 0)
                intervalStart = curX - (curX % (60000L * interval));

            if ((curX - intervalStart) / 60000 < interval) {
                yval += dp.getY();
            } else {
                if (average && count > 0)
                    yval = Math.round((float) yval / count);
                retSet.add(new DataPoint(intervalStart, yval));
                count = 0;
                intervalStart = curX;
                yval = dp.getY();
            }
            if (!average || dp.getY() > 0) {
                count++;
            }
        }

        if (average && count > 0) {
            yval = Math.round((float) yval / count);
        }
        retSet.add(new DataPoint(intervalStart, yval));
        return retSet;
    }

    /**
     * Return a DataSet formed by dividing this set by the one
     * provided.  Assumes X data is rounded to the nearest minute,
     * and clips data that can't be correlated between the two sets.
     * Behavior is undefined if intervals of the data do not match.
     */
    public DataSet divideBy(DataSet ds) {
        Iterator<DataPoint> mdps = getDataPoints();
        Iterator<DataPoint> odps = ds.getDataPoints();

        DataSet retSet = new DataSet(size());

        DataPoint mdp;
        DataPoint odp;

        if (mdps.hasNext() && odps.hasNext()) {
            mdp = mdps.next();
            odp = odps.next();

            // Clip data that doesn't match
            while (mdp.getX() + 30000 < odp.getX() && mdps.hasNext()) {
                mdp = mdps.next();
            }

            while (odp.getX() + 30000 < mdp.getX() && odps.hasNext()) {
                odp = odps.next();
            }

            retSet.add(new DataPoint(mdp.getX(),
                                     Math.round((float) mdp.getY() / odp.getY())));

            while (mdps.hasNext() && odps.hasNext()) {
                mdp = mdps.next();
                odp = odps.next();

                retSet.add(new DataPoint(mdp.getX(),
                                         Math.round((float) mdp.getY() / odp.getY())));
            }
        }

        return retSet;
    }

    /**
     * @param l The number to multiply all Y values in the set by.
     * @return A new DataSet representing the original multiplied by the provided long.
     */
    public DataSet multiplyBy(long l) {
        DataSet retset = new DataSet(size());
        Iterator<DataPoint> i = getDataPoints();
        while (i.hasNext()) {
            DataPoint dp = i.next();
            retset.add(new DataPoint(dp.getX(), dp.getY() * l));
        }
        return retset;
    }
}
