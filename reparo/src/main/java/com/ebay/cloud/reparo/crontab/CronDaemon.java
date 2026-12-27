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

/**
 * This class provides the thread for listening on various crontabs.  It notifies
 * the crontab when it's time to notify a listener.
 *
 * @author Mike Dubman
 * @version 1.0
 */
public class CronDaemon implements Runnable {

    protected Crontab mgr;
    protected Thread thread;
    private long sleepUntil = -1;
    private boolean shutdown = false;

    public CronDaemon(Crontab mgr, boolean isDaemon, String waiterName) {
        this.mgr = mgr;
        thread = new Thread(this, waiterName);
        thread.setDaemon(isDaemon);
    }

    public synchronized void start() {
        thread.start();
    }

    /**
     * Updates the time it should sleep until
     *
     * @param sleepUntil absolute system time to sleep until
     */
    public synchronized void update(long sleepUntil) {
        this.sleepUntil = sleepUntil;
        notifyAll();
    }

    /**
     * Restarts the cron daemon
     *
     * @param sleepUntil the absolute time to sleep until
     */
    public synchronized void restart(long sleepUntil) {
        this.sleepUntil = sleepUntil;
        notifyAll();
    }

    /**
     * Stops the thread
     */
    public synchronized void stop() {
        shutdown = true;
        // notify causes a hang...
        //notify();
    }

    public synchronized void run() {
        while (!shutdown) {
            try {

                // check if there's crontab entries here
                if (sleepUntil <= 0) {

                    // no crontab entry here. So wait for a new crontab entry to come along.
                    wait(5000000);
                } else {

                    // yes, there's an crontab entry here. Wait until the crontab entry is ready.
                    long timeout = sleepUntil - System.currentTimeMillis();

                    if (timeout > 0) {
                        wait(timeout);
                    }
                }

                // now that we've awakened again, check if an crontab entry 
                // is due (within 1 second)
                if (sleepUntil >= 0 &&
                    (sleepUntil - System.currentTimeMillis() < 1000)) {

                    // yes, an crontab entry is ready. Notify the listeners.
                    sleepUntil = -1;
                    mgr.notifyListeners();
                }
            } catch (InterruptedException e) {
                LOG.ERROR(this, "Crontab daemon interrupted...");
                shutdown = true;
            }
        }
    }
}
