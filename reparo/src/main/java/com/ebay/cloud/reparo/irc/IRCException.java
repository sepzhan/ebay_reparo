package com.ebay.cloud.reparo.irc;

public class IRCException extends Exception {
    private static final long serialVersionUID = 1L;

    public IRCException(String str) {
        super(str);
    }

    public IRCException(Exception e) {
        super(e);
    }
}
