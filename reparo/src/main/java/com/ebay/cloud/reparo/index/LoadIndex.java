package com.ebay.cloud.reparo.index;

import java.io.File;
import java.net.URLEncoder;
import java.util.ArrayList;
import java.util.List;

import org.apache.commons.lang.StringUtils;

import com.ebay.cloud.reparo.api.data.Entity;
import com.ebay.cloud.reparo.config.PaasContext;
import com.ebay.cloud.reparo.iaas.IaasManager;
import com.ebay.cloud.reparo.stateserver.StateServer;
import com.ebay.cloud.reparo.stateserver.StateConstants;
import com.ebay.cloud.reparo.util.DateUtil;
import com.ebay.cloud.reparo.util.LOG;

/*
** Load the index for Application Services and Instances into 
** a ternary tree.
*/
public class LoadIndex {
    private static final IaasManager s_iaasManager = IaasManager.getInstance();

    public static Index load(IndexManager indexManager, final String source) {
        File tprimary = indexManager.getPath(source, IndexManager.TYPEAHEAD_INDEX, false, false);
        File tnew = indexManager.getPath(source, IndexManager.TYPEAHEAD_INDEX, true, false);
        if (tnew.exists()) {
            Index i = load(tnew);
            if (i != null) {
            	try {
            		String srcdir = IndexManager.getSourceKey(source);
                    if (!StringUtils.isBlank(srcdir)) {
                        srcdir = "/" + srcdir;
                    }
                    File baseDir = new File(System.getProperty("catalina.base"), "indexes");
                    File tbackup = new File(baseDir + srcdir, IndexManager.TYPEAHEAD_INDEX + "-backup.gz");
            		if (tprimary.exists()) {
            			tprimary.renameTo(tbackup);
            		}
            	}catch(Exception e) {
                    LOG.WARN(LoadIndex.class, "Failed to backup primary index file: " + e.getMessage());
                }
                tnew.renameTo(tprimary);
                return i;
            }
        }

        if (tprimary.exists()) {
            return load(tprimary);
        }
        

        return null;
    }

    private static Index load(final File src) {
    	boolean good = false;
        try {
            List<Entity> entities = LoadUtil.load(src, BuildIndex.FORMATS, 3);
            if (entities != null) {
                List<Entity> list = new ArrayList<Entity>();
                TernaryTree tree = new TernaryTree(src.getName() + " indexed " + DateUtil.format(src.lastModified()));
                for (Entity e : entities) {
                    if (IndexManager.RACK.equals(e.getType())) {
                        int pos = e.getName().indexOf(':');
                        if (pos > 0) {
                            e.set("datacenter", e.getName().substring(0, pos));
                        }
                        addSearch(tree, list, e, e.getName());
                    } else if (IndexManager.ASSET.equals(e.getType())) {
                        if(StringUtils.equalsIgnoreCase("GPU", e.get(StateConstants.SKU))) {
                            e.set(StateConstants.COMPUTETYPE, StateConstants.COMPUTETYPE_AI);
                        }else {
                            e.set(StateConstants.COMPUTETYPE, StateConstants.UNPROVISIONED);
                            if (!e.contains(StateConstants.ACCOUNT_LABEL)) {
                                e.set(StateConstants.ACCOUNT_LABEL, StateConstants.UNPROVISIONED);
                            }
                        }
                        addSearch(tree, list, e, e.getName());
                        addSearch(tree, null, e, e.get(StateConstants.SERIAL));
                    } else if (IndexManager.SERVER.equals(e.getType())) {
                        if ("SACHECK".equals(e.get(StateConstants.ADMINSTATUS))) {
                            e.set(StateConstants.FAULTCODE, e.get(StateConstants.ADMINSTATUS));
                        }
                        if (e.contains(StateConstants.OSCOMPUTEPROFILE)) {
                            e.set(StateConstants.OSCOMPUTEPROFILE, 
                                cleanupOSProfile(e.get(StateConstants.OSCOMPUTEPROFILE)));
                        }
                        if (e.contains(StateConstants.OSCOMPUTEVERSION)) {
                            e.set(StateConstants.OSCOMPUTEVERSION, 
                                cleanupOSVersion(e.get(StateConstants.OSCOMPUTEVERSION)));
                        }
                        if (!e.contains(StateConstants.OSCOMPUTEVERSION)) {
                            e.set(StateConstants.OSPROFILE, StateConstants.OSPROFILE_UNKNOWN);
                            e.set(StateConstants.BLESSED, Boolean.toString(false));
                            e.set(StateConstants.COMPLIANT, 
                                s_iaasManager.getCompliance(BuildIndex.UNKNOWN));
                        } else if (!BuildIndex.UNKNOWN.equals(e.get(StateConstants.OSCOMPUTEVERSION))) {
                            final String profile = buildOSProfile(e);
                            e.set(StateConstants.OSPROFILE, profile);
                            e.set(StateConstants.BLESSED, 
                                Boolean.toString(s_iaasManager.isBlessedProfile(profile)));
                            e.set(StateConstants.COMPLIANT, 
                                s_iaasManager.getCompliance(profile));
                        } else {
                            e.set(StateConstants.OSPROFILE, StateConstants.OSPROFILE_UNKNOWN);
                            e.set(StateConstants.BLESSED, Boolean.toString(false));
                            e.set(StateConstants.COMPLIANT, 
                                s_iaasManager.getCompliance(BuildIndex.UNKNOWN));
                        }
                        
                        String name = e.getName();
                        if (StringUtils.isBlank(name) || BuildIndex.UNKNOWN.equals(name)) {
                        	name = e.get(StateConstants.IP);
                        }
                        addSearch(tree, list, e, name);
                        addSearch(tree, null, e, e.get(StateConstants.IP));
                        addSearch(tree, null, e, e.get(StateConstants.ASSETID));
                    } else if (IndexManager.VM.equals(e.getType())) {
                        if ("SACHECK".equals(e.get(StateConstants.ADMINSTATUS))) {
                            e.set(StateConstants.FAULTCODE, e.get(StateConstants.ADMINSTATUS));
                        }

                        if (e.contains(StateConstants.OSCOMPUTEPROFILE)) {
                            e.set(StateConstants.OSCOMPUTEPROFILE, 
                                cleanupOSProfile(e.get(StateConstants.OSCOMPUTEPROFILE)));
                        }
                        if (e.contains(StateConstants.OSCOMPUTEVERSION)) {
                            e.set(StateConstants.OSCOMPUTEVERSION, 
                                cleanupOSVersion(e.get(StateConstants.OSCOMPUTEVERSION)));
                        }
                        if (!e.contains(StateConstants.OSCOMPUTEVERSION)) {
                            e.set(StateConstants.OSPROFILE, StateConstants.OSPROFILE_UNKNOWN);
                            e.set(StateConstants.BLESSED, Boolean.toString(false));
                            e.set(StateConstants.COMPLIANT, 
                                s_iaasManager.getCompliance(BuildIndex.UNKNOWN));
                        } else if (!BuildIndex.UNKNOWN.equals(e.get(StateConstants.OSCOMPUTEVERSION))) {
                            final String profile = buildOSProfile(e);
                            e.set(StateConstants.OSPROFILE, profile);
                            e.set(StateConstants.BLESSED, 
                                Boolean.toString(s_iaasManager.isBlessedProfile(profile)));
                            e.set(StateConstants.COMPLIANT, 
                                s_iaasManager.getCompliance(profile));
                        } else {
                            e.set(StateConstants.OSPROFILE, StateConstants.OSPROFILE_UNKNOWN);
                            e.set(StateConstants.BLESSED, Boolean.toString(false));
                            e.set(StateConstants.COMPLIANT, 
                                s_iaasManager.getCompliance(BuildIndex.UNKNOWN));
                        }
                        addSearch(tree, list, e, e.getName());
                        addSearch(tree, null, e, e.get(StateConstants.IP));
                    } else if (IndexManager.APPLICATION.equals(e.getType())) {
                        e.setName(e.get(StateConstants.APPSERVICE));
                        e.set(StateConstants.APPSERVICE_ID, 
                            URLEncoder.encode(e.get(StateConstants.APPSERVICE_ID)));
                        e.set(StateConstants.ENVIRONMENT_ID, 
                            URLEncoder.encode(e.get(StateConstants.ENVIRONMENT_ID), "UTF-8"));

                        // Applications with different COS have the same name
                        int hashCode = (e.getType() +
                            e.get(StateConstants.CLASS_OF_SERVICE) +
                            e.get(StateConstants.APPSERVICE_ID)).hashCode();
                        e.setHash(hashCode);
                        addSearch(tree, list, e, e.getName());
                    } else if (IndexManager.INSTANCE.equals(e.getType())) {
                        e.set(StateConstants.INSTANCE_ID, 
                            URLEncoder.encode(e.get(StateConstants.INSTANCE_ID)));
                        e.set(StateConstants.APPSERVICE_ID, 
                            URLEncoder.encode(e.get(StateConstants.APPSERVICE_ID)));
                        e.set(StateConstants.ENVIRONMENT_ID, 
                            URLEncoder.encode(e.get(StateConstants.ENVIRONMENT_ID), "UTF-8"));
                        addSearch(tree, list, e, e.getName());
                        addSearch(tree, null, e, e.get(StateConstants.IP));
                    } else if (IndexManager.KVM.equals(e.getType())) {
                    	addSearch(tree, list, e, e.getName());
                        addSearch(tree, null, e, e.get(StateConstants.SERVERIP));
                    } else if (IndexManager.SWITCH.equals(e.getType())) {
                        addSearch(tree, list, e, e.getName());
                        addSearch(tree, null, e, e.get(StateConstants.IP));
                    }
                }
                good = true;
                return new SearchIndex(src.lastModified(), tree, list);
            }
        } catch (Throwable e) {
        	good = false;
            LOG.ERROR(LoadIndex.class, e, "Unexpected indexer error.");
        } finally{
        	if(!good){
        		LOG.ERROR(LoadIndex.class, "Finally - Unexpected indexer error.");
        	} else {
        		LOG.INFO(LoadIndex.class, "Finally - Good set to true.");
        	}
        	
        	 
        }

        return null;
    }

    public static String buildOSProfile(Entity e) {
        String profile = e.get(StateConstants.OSCOMPUTEPROFILE);
        if (e.contains(StateConstants.OSCOMPUTEVERSION) &&
            !"*".equals(e.get(StateConstants.OSCOMPUTEVERSION))) {
            profile += " " + e.get(StateConstants.OSCOMPUTEVERSION);
        }

        return profile;
    }

    public static String cleanupOSVersion(String osversion) {
        if (StringUtils.isBlank(osversion) || (osversion.length() > 6)) {
            return "*";
        }

        int pos = osversion.trim().indexOf(' ');
        if (pos > 0) {
            return osversion.substring(0, pos).trim();
        }

        return osversion;
    }

    public static String cleanupOSProfile(String osprofile) {
        if (StringUtils.isBlank(osprofile)) {
            return "";
        }
        if (osprofile.startsWith("http://") || osprofile.startsWith("https://")) {
            return "C3-unknown";
        }

        int pos = osprofile.trim().indexOf(' ');
        if (pos > 0) {
            return osprofile.substring(0, pos).trim();
        }

        return osprofile;
    }

    private static void addSearch(TernaryTree tree, List<Entity> list, 
        final Entity e, final String title) {

        if (StringUtils.isBlank(title) || BuildIndex.UNKNOWN.equals(title)) {
            return;
        }

        String t = title.replaceAll(" +", " ").toLowerCase();
        if (list != null) {
            list.add(e);
        }
        List<Entity> slist = tree.get(t);
        if (slist == null) {
            slist = new ArrayList<Entity>(1);
            slist.add(e);
            tree.put(t, slist);
        } else {
            for (Entity sl : slist) {
                if (sl.getHash() == e.getHash()) {
                    return;
                }
            }
            slist.add(e);
        }
    }
}
