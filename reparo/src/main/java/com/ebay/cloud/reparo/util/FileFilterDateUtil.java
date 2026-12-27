package com.ebay.cloud.reparo.util;

import java.io.*;
import java.text.*;
import java.util.*;

/*
** Filter files by date.  Used to clean logs directory at startup.
*/
public class FileFilterDateUtil implements FilenameFilter {
    String date;
    SimpleDateFormat sdf;

    public FileFilterDateUtil(String date) {
        this.date = date;
        sdf = new SimpleDateFormat("yyyy-MM-dd");
    }

    public boolean accept(File dir, String name) {
        Date d = new Date(new File(dir, name).lastModified());
        String current = sdf.format(d);
        return (date.compareTo(current) > 0);
    }
}
