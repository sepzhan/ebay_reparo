package com.ebay.cloud.reparo.index;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileInputStream;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.URLEncoder;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.HashMap;
import java.util.zip.GZIPInputStream;

import org.apache.commons.lang.StringUtils;

import com.ebay.cloud.reparo.api.data.Entity;
import com.ebay.cloud.reparo.stateserver.StateConstants;
import com.ebay.cloud.reparo.util.DateUtil;
import com.ebay.cloud.reparo.util.LOG;

/*
** Load index.
*/
public class LoadUtil {

    public static void headers(OutputStream out, String index, String[] formats) 
        throws java.io.IOException {
        StringBuilder buf = new StringBuilder();
        buf.append("# INDEX ").append(index).append(": ");
        buf.append(DateUtil.now()).append('\n');
        for (String format : formats) {
            buf.append("# FORMAT ").append(format).append('\n');
        }
        out.write(buf.toString().getBytes());
    }

    
    public static HashMap<String,Boolean> load(final File src, final String[] defaultFormats) {
            LOG.DEBUG(LoadUtil.class, "Loading index " + src.getPath());
            HashMap<String,Boolean> statusMap = new HashMap<String,Boolean>();
            
            
            String prefix = "X|";
        	int assetIdIdx = 4;
        	int healthStatusIdx = 9;
        	try{
	        	for (String format : BuildIndex.FORMATS) {            	
	                LoadFormat loadFormat = new LoadFormat(format);
	                String type = loadFormat.getType();
	                if ("Asset".equalsIgnoreCase(type)){
	                	prefix =  loadFormat.getId()+"|";
	                	String[] tags = loadFormat.getArgs();
	                	for (int i=0; i<tags.length; i++){
	                		if("assetid".equalsIgnoreCase(tags[i])){
	                			assetIdIdx = i;
	                		}else if("healthstatus".equalsIgnoreCase(tags[i])){
	                			healthStatusIdx = i;
	                		}                		
	                	}                	
	                }                
	            }
        	}catch(Exception ignore){}
            InputStream in = null;
            BufferedReader r = null;
            try {
                if (!src.exists()) {
                    return null;
                }
                in = new GZIPInputStream(new FileInputStream(src), 65536);
                r = new BufferedReader(new InputStreamReader(in, "UTF-8"), 65536);
                
                String sCurrentLine;
                while ((sCurrentLine = r.readLine()) != null) {
                	try{
	                	if (sCurrentLine.startsWith(prefix)){
	    					String[] list = sCurrentLine.split("\\|");
	    					String status = list[healthStatusIdx];
	    					String assetid = list[assetIdIdx];
	    					if(status.equalsIgnoreCase("maintenance")){    						
	    						statusMap.put(assetid, Boolean.FALSE);    					
	    					}else{
	    						statusMap.put(assetid, Boolean.TRUE);
	    					}    					
	    				}
                	}catch(Exception ignore){}                	
                }
                
                return statusMap;
            } catch (Exception e) {
                LOG.ERROR(LoadUtil.class, e, "Failure reading index: " + src.getPath());
            } finally {
                if (in != null) {
                    try {
                        in.close();
                    } catch (Exception oe) {
                        LOG.DEBUG(LoadUtil.class, oe, "Failure closing input stream");
                    }
                }
                if (r != null) {
                    try {
                        r.close();
                    } catch (Exception oe) {
                        LOG.DEBUG(LoadUtil.class, oe, "Failure closing input stream");
                    }
                }
            }
            return null;
        }
    
    
    
    public static List<Entity> load(final File src, final String[] defaultFormats, 
        int expected) {
        LOG.DEBUG(LoadUtil.class, "Loading index " + src.getPath());
        InputStream in = null;
        BufferedReader r = null;
        try {
            if (!src.exists()) {
                return null;
            }
            in = new GZIPInputStream(new FileInputStream(src), 65536);
            r = new BufferedReader(new InputStreamReader(in, "UTF-8"), 65536);

            Map<String, LoadFormat> formats = new HashMap<String, LoadFormat>();
            for (String format : defaultFormats) {
                LoadFormat loadFormat = new LoadFormat(format);
                formats.put(loadFormat.getId(), loadFormat);
            }

            List<Entity> entities = new ArrayList<Entity>();
            String line;
            while ((line = r.readLine()) != null) {
                if (line.startsWith("# FORMAT ")) {
                    LoadFormat loadFormat = new LoadFormat(line.substring(9));
                    formats.put(loadFormat.getId(), loadFormat);
                    continue;
                }
                if (StringUtils.isBlank(line) || line.startsWith("#")) {
                    continue;
                }

                String[] args = StringUtils.splitPreserveAllTokens(line, '|');
                if (args.length < expected) {
                    LOG.DEBUG(LoadUtil.class, "Skipping index [" + args.length + 
                        " vs " + expected + "]: " + line);
                    continue;
                }

                LoadFormat loadFormat = formats.get(args[0]);
                if (loadFormat == null) {
                    LOG.DEBUG(LoadUtil.class, "Skipping unknown format [" + 
                        args[0] + "]: " + line);
                    continue;
                }

                String[] format = loadFormat.getArgs(); 
                if (format.length > args.length) {
                    LOG.DEBUG(LoadUtil.class, "Skipping invalid format [" + 
                        format.length + " vs " + args.length + "]: " + line);
                    continue;
                }

                Entity entity = new Entity(loadFormat.getService(), 
                    loadFormat.getType(), loadFormat.getPkey());
                for (int idx = 1; idx < format.length; idx++) {
                    entity.set(format[idx], args[idx]);
                }
                entity.setName(entity.get(loadFormat.getPkey()));
                entities.add(entity);
            }

            LOG.DEBUG(LoadUtil.class, "Loaded index with " + entities.size() + " entries");
            return entities;
        } catch (Exception e) {
            LOG.ERROR(LoadUtil.class, e, "Failure reading index: " + src.getPath());
        } finally {
            if (in != null) {
                try {
                    in.close();
                } catch (Exception oe) {
                    LOG.DEBUG(LoadUtil.class, oe, "Failure closing input stream");
                }
            }
            if (r != null) {
                try {
                    r.close();
                } catch (Exception oe) {
                    LOG.DEBUG(LoadUtil.class, oe, "Failure closing input stream");
                }
            }
        }

        return null;
    }

    public static class LoadFormat {
        private final String m_id;
        private final String m_service;
        private final String m_type;
        private final String m_pkey;
        private final String[] m_args;

        public LoadFormat(final String format) {
            int space = format.indexOf(' ');
            m_service = format.substring(0, space).trim();
            int tail = format.indexOf(' ', space + 1);
            m_type = format.substring(space + 1, tail).trim();
            space = tail;
            tail = format.indexOf(' ', space + 1);
            m_pkey = format.substring(space + 1, tail).trim();

            m_args = StringUtils.splitPreserveAllTokens(format.substring(tail).trim(), '|');
            m_id = m_args[0];
        }

        public String getId() {
            return m_id;
        }
        public String getService() {
            return m_service;
        }
        public String getType() {
            return m_type;
        }
        public String getPkey() {
            return m_pkey;
        }
        public String[] getArgs() {
            return m_args;
        }

        public String toString() {
            return m_id + " | " + m_service + " | " +
                m_type + " | " + m_pkey + " | " + m_args.length;
        }
    }

}
