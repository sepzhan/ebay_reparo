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
 * A simple counter, mainly here to catch the counts that roll
 * past the end of the rolling counter, but can be used as a
 * standalone counter as well.
 */
class SimpleCounter
{
    long m_value;

    protected SimpleCounter()
    {
        m_value = 0;
    }

    /**
     * Add one to the current value.
     */
    public void increment()
    {
        m_value++;
    }

    /**
     * Add the specified value to the current value.
     *
     * @param value The value to be added.
     */
    public void add(long value)
    {
        m_value += value;
    }

    /**
     * Set the current value to the specified value.
     */
    public void set(long value)
    {
        m_value = value;
    }

    /**
     * Return the current value of this counter.
     */
    public long getValue()
    {
        return m_value;
    }

    /**
     * Add the specified value.  Specified by RotateListener.
     *
     * @param time  The start time represented by this sample.  Ignored.
     * @param value The value being passed by the notifying counter.
     */
    public void notifyRotation(long time, long value)
    {
        add(value);
    }
}
