package com.ebay.cloud.reparo.index;

import java.io.File;
import java.io.FileOutputStream;
import java.io.OutputStream;
import java.util.List;
import java.util.zip.GZIPOutputStream;

import org.apache.commons.lang.StringUtils;

import com.ebay.cloud.reparo.config.PaasContext;
import com.ebay.cloud.reparo.db.Messages;
import com.ebay.cloud.reparo.util.LOG;

/*
** Index Messages
*/
public class BuildMessaging extends Task implements Runnable {
    public static final String[] FORMATS = {
        "MESSAGING Message id M|id|date|message"
    };

    public BuildMessaging() {
        super(IndexManager.MESSAGING_INDEX, "MESSAGING Index for all system messages");
    }

    public boolean build() {
        OutputStream out = null;
        try {
            IndexManager indexManager = IndexManager.getInstance();
            File src = indexManager.getPath(indexManager.getMaster(),
                IndexManager.MESSAGING_INDEX, false, true);
            File dst = indexManager.getPath(indexManager.getMaster(),
                IndexManager.MESSAGING_INDEX, true, false);
            out = new GZIPOutputStream(new FileOutputStream(src));
            LoadUtil.headers(out, IndexManager.MESSAGING_INDEX, FORMATS);

            if (!indexMessages(out)) {
                return false;
            }

            ((GZIPOutputStream)out).finish();
            ((GZIPOutputStream)out).flush();
            out.close();
            out = null;
            if (isCancelled()) { 
                return false;
            }

            src.renameTo(dst);
            boolean reloaded = indexManager.reloadIndex(indexManager.getMaster(),
                IndexManager.MESSAGING_INDEX);
            if (reloaded) {
                LOG.DEBUG(this, "Index reloaded, now deploying index");
                indexManager.deployIndex(indexManager.getMaster(),
                    IndexManager.MESSAGING_INDEX, null);
            }
            return true;
        } catch (Exception e) {
            LOG.ERROR(this, e, "Failure building MESSAGING index");
        } finally {
            if (out != null) {
                try {
                    out.close();
                } catch (Exception oe) {
                    //ignore
                }
            }
        }

        return false;
    }

    private boolean indexMessages(OutputStream out) throws Exception {
        List<Messages.Message> messages = Messages.load();
        if (messages != null && messages.size() > 0) {
            for (Messages.Message m : messages) {
                if (isCancelled()) {
                    break;
                }
                StringBuilder buf = new StringBuilder();
                buf.append("M|").append(Long.toString(m.getId())).append('|');
                buf.append(m.getDate()).append('|');
                String msg = m.getMessage();
                if (StringUtils.isBlank(msg)) {
                    continue;
                }
                buf.append(msg.replace('|', '.').replace('\n', ' ').trim()).append('|');
                out.write(buf.toString().getBytes());
                out.write('\n');
            }
        }
        return true;
    }
}
