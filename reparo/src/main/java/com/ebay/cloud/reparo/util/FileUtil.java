package com.ebay.cloud.reparo.util;

import java.io.File;
import java.util.Calendar;
import java.text.SimpleDateFormat;

public class FileUtil
{
    public static boolean exists(String path)
    {
        File f = new File(path);
        return f.exists();
    }

    public static long size(String path)
    {
        return size(new File(path));
    }

    public static long size(File file)
    {
        if (!file.exists())
            return 0;

        if (file.isFile())
            return file.length();
        File[] files = file.listFiles();
        long size = 0;
        if (files != null) {
            for (File file1 : files) {
                size += size(file1);
            }
        }
        return size;
    }

    public static long age(File file)
    {
        if (!file.exists())
            return 0;

        return System.currentTimeMillis() - file.lastModified();
    }

    public static void verifyPath(String path)
    {
        File f = new File(path);
        if (!f.exists())
        {
            try
            {
                if (!f.mkdirs())
                {
                    LOG.ERROR(FileUtil.class,
                              "Failure verifying/creating path: " + path);
                }
            }
            catch (Exception e)
            {
                LOG.ERROR(FileUtil.class, e,
                          "Failure verifying/creating path: " + path);
            }
        }
    }

    public static void cleanupFiles(String path)
    {
        cleanupFiles(path, 0);
    }

    public static void cleanupFiles(String path, int maxdays)
    {
        File dir = new File(path);
        if ((dir.exists()) && (dir.isDirectory()))
        {
            try
            {
                File[] children;
                if (maxdays > 0)
                {
                    SimpleDateFormat sdf = new SimpleDateFormat("yyyy-MM-dd");
                    Calendar cal = Calendar.getInstance();
                    cal.add(Calendar.DATE, -30);
                    FileFilterDateUtil filter = new FileFilterDateUtil(sdf.format(cal.getTime()));

                    children = dir.listFiles(filter);
                }
                else
                {
                    children = dir.listFiles();
                }

                for (File f : children)
                {
                    try
                    {
                        f.delete();
                    }
                    catch (Exception e)
                    {
                        LOG.WARN(FileUtil.class, e,
                                 "Failure cleaning up file: " +
                                 f.getAbsolutePath());
                    }
                }
            }
            catch (Exception e)
            {
                LOG.ERROR(FileUtil.class, e,
                          "Failure cleaning up path: " + path);
            }
        }
    }
}
