package com.ebay.cloud.reparo.irc;

import java.util.List;

import com.ebay.cloud.reparo.config.PaasContext;
import com.ebay.cloud.reparo.irc.pircbot.NickAlreadyInUseException;
import com.ebay.cloud.reparo.irc.pircbot.PircBot;
import com.ebay.cloud.reparo.util.LOG;

public class IRCBot extends PircBot {

    public IRCBot() {
        Runtime.getRuntime().addShutdownHook(new Thread() {
            public void run() {
                // we add a JVM Hook here to quit the IRC chat room cleanly.
                disconnect();
            }
        });
    }

    @Override
    public void onDisconnect() {
        LOG.DEBUG(this, "onDisconnect()!!!");
        while (!isConnected()) {
            try {
                reconnect();
                //join channel
                this.joinChannels(PaasContext.getProperty("irc.channel", "#ops"));
            } catch (Exception e) {
                try {
                    Thread.sleep(15 * 1000);
                } catch (Exception exception) {
                }
            }
        }
    }

    @Override
    public void onMessage(String channel, String sender, String login, String hostname, String message) {
        return;
    }

    @Override
    public void onPrivateMessage(String sender, String login, String hostname, String message) {
    }

    @Override
    protected void onKick(String channel, String kickerNick, String kickerLogin, String kickerHostname, String recipientNick, String reason) {
        LOG.DEBUG(this, "onKick()...will rejoin.. channel=" + channel);
        this.joinChannel(channel);
        LOG.DEBUG(this, "rejoin...ok channel=" + channel);
    }

    private String getHostName() {
        try {
            return java.net.InetAddress.getLocalHost().getHostName();
        } catch (Exception e) {
            LOG.ERROR(this, e, "error in getting host name");
        }
        return null;
    }

    public void start() throws IRCException {
        LOG.DEBUG(this, "IRCBot.start()...");
        String hostname = getHostName();
        if (hostname == null) {
            hostname = "0";
        }
        String botName = PaasContext.getProperty("irc.botname", "ReparoBot_") + hostname;
        super.setVerbose(false);
        try {
            this.setName(botName);
            //this.setAutoNickChange(true);
            this.connect(PaasContext.getProperty("irc.host", "irc.ebay.com"), 
                PaasContext.getIntProperty("irc.port", 6667), PaasContext.getIntProperty("irc.timeout", 15000));
            LOG.DEBUG(this, "IRCBot.start() to " + PaasContext.getProperty("irc.host", "irc.ebay.com") + "...ok");
        } catch (NickAlreadyInUseException naiue) {
            LOG.DEBUG(this, botName + " " + naiue.getMessage());
            throw new IRCException(naiue);
        } catch (Exception e) {
            LOG.DEBUG(this, e, "error in IRCBot start");
            throw new IRCException(e);
        }
        this.joinChannels(PaasContext.getProperty("irc.channel", "#ops"));
    }

    private void joinChannels(String channel) throws IRCException {
        LOG.DEBUG(this, "joinChannel...channel=" + channel);
        this.joinChannel(channel);
        LOG.DEBUG(this, "joinChannel...channel=" + channel + " ...ok");
    }

    public synchronized void sendPublicMessage(String message) {
        LOG.DEBUG(this, String.format("sending message: channel=%s, message=%s", PaasContext.getProperty("irc.channel", "#ops"), message));
        sendRawLineViaQueue("NOTICE " + PaasContext.getProperty("irc.channel", "#ops") + " :" + message);
        LOG.DEBUG(this, "sending message is ok..");
    }


    public synchronized void sendPrivateMessage(String message, String user) {
        LOG.DEBUG(this, String.format("sending message: user=%s, message=%s", user, message));
        sendRawLineViaQueue("NOTICE " + user + " :" + message);
        LOG.DEBUG(this, "sending message is ok..");
    }
}
