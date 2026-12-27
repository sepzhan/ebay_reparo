package com.ebay.cloud.reparo.irc;

import com.ebay.cloud.reparo.config.PaasContext;
import com.ebay.cloud.reparo.util.LOG;
import com.ebay.kernel.initialization.BaseInitializable;
import com.ebay.kernel.initialization.Initializable;
import com.ebay.kernel.initialization.InitializationContext;

public class IRCManager {
    private static Initializable s_initializable = null;
    private static IRCManager s_instance = null;
    private IRCBot m_bot = null;

    // Used with unit tests only!
    public static void setInstance(final IRCManager ircManager) {
        s_instance = ircManager;
    }

    public static synchronized Initializable getInitializable() {
        if (s_initializable == null) {
            BaseInitializable initializable = new BaseInitializable() {
                protected void initialize(final InitializationContext context) {
                    try {
                        s_instance = new IRCManager();
                    } catch (Exception e) {
                        LOG.ERROR(IRCManager.class, e,
                            "Failure initializing IRC manager.");
                        throw new RuntimeException("Can't init IRC Manager", e);
                    }
                }
                protected void shutdown(final InitializationContext context) {
                    s_initializable = null;
                }
            };
            s_initializable = initializable;
            return s_initializable;
        }
        return s_initializable;
    }


    public static synchronized IRCManager getInstance() {
        if (s_instance == null) {
            getInitializable();
        }
        if (s_instance == null) {
            LOG.FATAL(IRCManager.class, Thread.currentThread().getStackTrace(),
                "IRC manager not initialized!");
        }
        return s_instance;
    }

    public IRCManager() {
        if (PaasContext.getBooleanProperty("irc.enable", false)) {
            try {
                m_bot = new IRCBot();
                m_bot.start();
             } catch (IRCException e) {
                m_bot = null;
                LOG.ERROR(this, "Can't start IRCBot!");
            }
        }
        LOG.INFO(this, "IRCManager initialized.");
    }

    public boolean sendMessage(final String message) {
        if (!PaasContext.getBooleanProperty("irc.enable", false) || m_bot == null) {
            LOG.DEBUG(this, "IRC is not enabled");
            return false;
        }

        try {
            m_bot.sendPublicMessage(message);
            return true;
        } catch (Exception e) {
            LOG.ERROR(this, e, "IRCManager failed sending to channel " + 
                PaasContext.getProperty("irc.channel", "#change") + 
                " with message " + message);
        }

        return false;
    }
}
