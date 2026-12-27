package com.ebay.cloud.reparo.index;

import java.io.File;
import java.nio.charset.Charset;
import java.util.Collection;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.HashMap;
import java.util.concurrent.ConcurrentHashMap;

import javax.servlet.http.HttpServletRequest;

import org.apache.commons.lang.StringUtils;
import org.apache.http.entity.mime.MultipartEntity;
import org.apache.http.entity.mime.content.FileBody;
import org.apache.http.entity.mime.content.StringBody;

import com.ebay.cloud.reparo.auth.LoginUtil;
import com.ebay.cloud.reparo.api.data.Entity;
import com.ebay.cloud.reparo.bm.management.DefaultPerfromRequest;
import com.ebay.cloud.reparo.api.data.EntityResult;
import com.ebay.cloud.reparo.config.PaasContext;
import com.ebay.cloud.reparo.config.StartupTasks;
import com.ebay.cloud.reparo.peers.PeersManager;
import com.ebay.cloud.reparo.stateserver.StateConstants;
import com.ebay.cloud.reparo.stateserver.StateServerUtil;
import com.ebay.cloud.reparo.stateserver.Validator;
import com.ebay.cloud.reparo.test.ValidateUtil;
import com.ebay.cloud.reparo.util.FileUtil;
import com.ebay.cloud.reparo.util.LOG;
import com.ebay.cloud.reparo.util.NetworkUtil;
import com.ebay.cloud.reparo.util.ServletUtils;
import com.ebay.cloud.reparo.util.NetworkUtil.OpType;
import com.ebay.kernel.initialization.BaseInitializable;
import com.ebay.kernel.initialization.Initializable;
import com.ebay.kernel.initialization.InitializationContext;

public class IndexManager {
    private static Initializable s_initializable = null;
    private static IndexManager s_instance = null;
    private boolean m_pause = false;
    private final String m_path;
    private final Map<String, Task> m_indexers;
    private final Map<String, Index> m_indexes;

    public final static String APPMON_INDEX = "Appmon";
    public final static String BREAKFIX_INDEX = "Breakfix";
    public final static String REPORTS_INDEX = "Reports";
    public final static String TICKETS_INDEX = "Tickets";
    public final static String TYPEAHEAD_INDEX = "Typeahead";
    public final static String DISCOVERY_INDEX = "Discovery";
    public final static String DIAGNOSTICS_INDEX = "Diagnostics";
    public final static String MESSAGING_INDEX = "Messaging";
    public final static String ALTUS_INDEX = "Altus";
    public final static String[] INDEXES = { 
        APPMON_INDEX, BREAKFIX_INDEX, DIAGNOSTICS_INDEX, DISCOVERY_INDEX, 
        MESSAGING_INDEX, REPORTS_INDEX, TICKETS_INDEX, TYPEAHEAD_INDEX, ALTUS_INDEX};

    public static final String APPLICATION = "Application";
    public static final String INSTANCE = "Instance";
    public static final String RACK = "Rack";
    public static final String NETWORK_EQUIPMENT = "Network Equipment";
    public static final String ASSET = "Asset";
    public static final String SERVER = "Server";
    public static final String VM = "VM";
    public static final String KVM = "KVM";
    public static final String WEBTIER = "WebTier";
    public static final String SWITCH = "Switch";

    public static IndexManager getInstance() {
        if (s_instance == null) {
            getInitializable();
        }
        if (s_instance == null) {
            LOG.FATAL(IndexManager.class, Thread.currentThread().getStackTrace(),
                "IndexManager is not initialized!");
        }
        return s_instance;
    }

    // Used with unit tests only!
    public static void setInstance(IndexManager indexManager) {
        s_instance = indexManager;
    }

    public static synchronized Initializable getInitializable() {
        if (s_initializable == null) {
            BaseInitializable initializable = new BaseInitializable() {
                protected void initialize(final InitializationContext context) {
                    try {
                        s_instance = new IndexManager();
                    } catch (Exception e) {
                        LOG.ERROR(IndexManager.class, e,
                            "Failure initializing index manager.");
                        throw new RuntimeException("Can't init index Manager", e);
                    }
                }
                protected void shutdown(final InitializationContext context) {
                    s_initializable = null;
                    if (s_instance != null) {
                        s_instance.shutdown();
                    }
                }
            };
            s_initializable = initializable;
            return s_initializable;
        }
        return s_initializable;
    }

    /**
     * Construct a Index Manager.
     */
    public IndexManager() throws Exception {
        File dir = new File(System.getProperty("catalina.base"), "indexes");
        m_path = dir.toString();
        for (String source : PaasContext.getListProperty("indexer.sources")) {
            FileUtil.verifyPath(m_path + "/" + source);
        }
        m_indexers = new HashMap<String, Task>();
        m_indexers.put(TYPEAHEAD_INDEX, new BuildIndex());
        m_indexers.put(TICKETS_INDEX, new BuildTickets());
        m_indexers.put(BREAKFIX_INDEX, new BuildBreakfix());
        m_indexers.put(REPORTS_INDEX, new BuildReports());
        m_indexers.put(DISCOVERY_INDEX, new BuildDiscoveryIndex());
        if (PaasContext.getBooleanProperty("indexer.apps.enable", true)) {
            m_indexers.put(APPMON_INDEX, new BuildAppmon());
        }
        m_indexers.put(DIAGNOSTICS_INDEX, new BuildDiagnostics());
        if (PaasContext.getBooleanProperty("messaging.enable", true)) {
            m_indexers.put(MESSAGING_INDEX, new BuildMessaging());
        }
        if (PaasContext.getBooleanProperty(ALTUS_INDEX, true)) {
        	m_indexers.put(ALTUS_INDEX, new BuildAltusIndex());
        }
        m_indexes = new ConcurrentHashMap<String, Index>();
        loadIndexes();
        LOG.INFO(this, "Index Manager initialized");
    }

    private void loadIndexes() {
        for (String source : PaasContext.getListProperty("indexer.sources")) {
            File newGz = getPath(source, TYPEAHEAD_INDEX, true, false);
            boolean freshBuildFound = newGz.exists();
            LOG.INFO(this, "loadIndexes: loading Typeahead source=" + source
                + " thread=" + Thread.currentThread().getName()
                + " Typeahead-new.gz.exists=" + newGz.exists());
            Index index = LoadIndex.load(this, source);
            if (index != null && index.numNodes() > 0) {
                addIndex(source, TYPEAHEAD_INDEX, index);
                ((SearchIndex)index).postLoadUpdate(this, source);
                try {
                    if (freshBuildFound) {
                        LOG.INFO(this, "loadIndexes: fresh build found, calling deployIndex");
                        //deployIndex(source, TYPEAHEAD_INDEX, null);
                    }
                } catch (Exception e) {
                    LOG.ERROR(this, e, "loadIndexes: failure deploying Typeahead index");
                }
            }
            index = LoadTickets.load(this, source);
            if (index != null && index.numNodes() > 0) {
                addIndex(source, TICKETS_INDEX, index);
                ((TicketIndex)index).postLoadUpdate(this, source);
            }
            index = LoadBreakfix.load(this, source);
            if (index != null && index.numNodes() > 0) {
                addIndex(source, BREAKFIX_INDEX, index);
                ((BreakfixIndex)index).postLoadUpdate(this, source);
            }
            index = LoadReports.load(this, source);
            if (index != null && index.numNodes() > 0) {
                addIndex(source, REPORTS_INDEX, index);
            }
            index = LoadDiscoveryIndex.load(this, source);
            if (index != null && index.numNodes() > 0) {
                addIndex(source, DISCOVERY_INDEX, index);
                ((DiscoveryIndex)index).postLoadUpdate(this, source);
            }
            index = LoadAppmon.load(this, source);
            if (index != null && index.numNodes() > 0) {
                addIndex(source, APPMON_INDEX, index);
                ((AppmonIndex)index).postLoadUpdate(this, source);
            }
            index = LoadDiagnostics.load(this, source);
            if (index != null && index.numNodes() > 0) {
                addIndex(source, DIAGNOSTICS_INDEX, index);
                ((DiagnosticsIndex)index).postLoadUpdate(this, source);
            }
            
			index = LoadMessaging.load(this, source);
			if (index != null && index.numNodes() > 0) {
				addIndex(source, MESSAGING_INDEX, index);
				((MessagingIndex) index).postLoadUpdate(this, source);
			}		

            index = LoadAltusIndex.load(this, source);
            if (index != null && index.numNodes() > 0) {
            	addIndex(source, ALTUS_INDEX, index);
            }
        }
    }

    public void shutdown() {
        try {
            // Kill any threads
            for (Task t : m_indexers.values()) {
                if (t.isRunning()) {
                    t.cancel();
                }
            }
        } catch (Exception e) {
            //ignore
        }
    }

    public synchronized boolean isPaused() {
        return m_pause;
    }
    public synchronized void setPaused(boolean pause, String user) {
        LOG.INFO(this, "IndexManager " + (pause ? "Paused" : "Unpaused") +
            " by " + user);
        m_pause = pause;
    }

    public static String getMaster() {
        return PaasContext.getProperty("indexer.master", "eBay");
    }

    public static String getSourceKey(String source) {
        if (StringUtils.isBlank(source) || source.equalsIgnoreCase(getMaster())) {
            return "";
        }
        return source;
    }

    public Collection<Task> getTasks() {
        return m_indexers.values();
    }
    public Task getTask(String indexName) {
        return m_indexers.get(indexName);
    }
    public boolean isRunning(String indexName) {
        Task t = getTask(indexName);
        return (t == null ? false : t.isRunning());
    }

    public Index getIndex(final String source, String indexName) {
        String srckey = getSourceKey(source);
        if (!StringUtils.isBlank(srckey)) {
            srckey = srckey + "/";
        }
        return m_indexes.get(srckey + indexName);
    }
    public boolean hasIndex(final String source, String indexName) {
        return (getIndex(source, indexName) != null);
    }

    private void addIndex(String source, String indexName, Index index) {
        String srckey = getSourceKey(source);
        if (!StringUtils.isBlank(srckey)) {
            srckey = srckey + "/";
        }
        m_indexes.put(srckey + indexName, index);
        LOG.INFO(this, "Added index: source=" + source + " index=" + indexName + " nodes=" + index.numNodes());
    }

    private void removeIndex(String source, String index) {
        String srckey = getSourceKey(source);
        if (!StringUtils.isBlank(srckey)) {
            srckey = srckey + "/";
        }
        m_indexes.remove(srckey + index);
    }


    public boolean reloadIndex(String source, String indexName) {
        if (TICKETS_INDEX.equals(indexName)) {
            Index index = LoadTickets.load(this, source);
            if (index != null && index.numNodes() > 0) {
                addIndex(source, indexName, index);
                ((TicketIndex)index).postLoadUpdate(this, source);
                return true;
            }
            return false;
        } else if (BREAKFIX_INDEX.equals(indexName)) {
            Index index = LoadBreakfix.load(this, source);
            if (index != null && index.numNodes() > 0) {
                addIndex(source, indexName, index);
                ((BreakfixIndex)index).postLoadUpdate(this, source);
                Index discovery = getIndex(source, DISCOVERY_INDEX);
                if (discovery != null) {
                    ((DiscoveryIndex)discovery).postLoadUpdate(this, source);
                }
                return true;
            }
            return false;
        } else if (REPORTS_INDEX.equals(indexName)) {
            Index index = LoadReports.load(this, source);
            if (index != null && index.numNodes() > 0) {
                addIndex(source, indexName, index);
                return true;
            }
            return false;
        } else if (DISCOVERY_INDEX.equals(indexName)) {
            Index index = LoadDiscoveryIndex.load(this, source);
            if (index != null && index.numNodes() > 0) {
                addIndex(source, indexName, index);
                ((DiscoveryIndex)index).postLoadUpdate(this, source);
                return true;
            }
            return false;
        } else if (ALTUS_INDEX.equals(indexName)) { 
        	Index index = LoadAltusIndex.load(this, source);
        	if (index != null && index.numNodes() > 0) {
        		addIndex(source, indexName, index);
        		//((AltusIndex)index).postLoadUpdate(this, source);
        		return true;
        	}
        	return false;
        } else if (APPMON_INDEX.equals(indexName)) {
            Index index = LoadAppmon.load(this, source);
            if (index != null && index.numNodes() > 0) {
                addIndex(source, indexName, index);
                ((AppmonIndex)index).postLoadUpdate(this, source);
                return true;
            }
            return false;
        } else if (DIAGNOSTICS_INDEX.equals(indexName)) {
            Index index = LoadDiagnostics.load(this, source);
            if (index != null && index.numNodes() > 0) {
                addIndex(source, indexName, index);
                ((DiagnosticsIndex)index).postLoadUpdate(this, source);
                return true;
            }
            return false;
        } else if (MESSAGING_INDEX.equals(indexName)) {
            Index index = LoadMessaging.load(this, source);
            if (index != null && index.numNodes() > 0) {
                addIndex(source, indexName, index);
                ((MessagingIndex)index).postLoadUpdate(this, source);
                return true;
            }
            return false;
        } else {
            Index index = LoadIndex.load(this, source);
            if (index != null && index.numNodes() > 0) {
                addIndex(source, indexName, index);
                ((SearchIndex)index).postLoadUpdate(this, source);
                Index tickets = getIndex(source, TICKETS_INDEX);
                if (tickets != null) {
                    ((TicketIndex)tickets).postLoadUpdate(this, source);
                }
                Index breakfix = getIndex(source, BREAKFIX_INDEX);
                if (breakfix != null) {
                    ((BreakfixIndex)breakfix).postLoadUpdate(this, source);
                }
                Index discovery = getIndex(source, DISCOVERY_INDEX);
                if (discovery != null) {
                    ((DiscoveryIndex)discovery).postLoadUpdate(this, source);
                }
                return true;
            }
            return false;
        }
    }

    private boolean deployIndex(String source, String indexName, String peer, String authCookie) {
        // Don't distribute to yourself
        if (PeersManager.getInstance().isLocalhost(peer)) {
            LOG.INFO(this, "deployIndex skipping self: index=" + indexName + " peer=" + peer);
            return true;
        }
        File f = getPath(source, indexName, false, false);
        if (f == null || !f.exists()) {
            LOG.INFO(this, "Failure deploy index to " + peer +
                ", index not found");
            return false;
        }
        

        LOG.INFO(this, "Deploying index " + source + " / " + indexName + " to " + peer);
        try {
            String urlstr = "http://" + peer + ":8080/UploadIndex?source=" + 
                source + "&index=" + indexName;
            MultipartEntity entity = new MultipartEntity();
            entity.addPart("indexFile", new FileBody(f, "application/zip"));
            entity.addPart("indexName",
                new StringBody(indexName, "text/plain", Charset.forName("UTF-8")));

            String tfToken = "Bearer " + DefaultPerfromRequest.getTrustFabricToken();
            String resp = NetworkUtil.perform(urlstr, entity, OpType.POST, null, null, null, null,
                tfToken, authCookie, NetworkUtil.POST_TIMEOUT, true);
            if (resp == null || !resp.startsWith("OK")) {
                LOG.ERROR(this, "Failed uploading index " + indexName + 
                    " to " + peer + " : " + resp);
                return false;
            }
            LOG.INFO(this, "deployIndex success: index=" + indexName + " peer=" + peer);
            return true;
        } catch (Exception e) {
            LOG.ERROR(this, e, "Failed distributing index " + indexName + " to " + peer);
        }

        return false;
    }

    public File getPath(String source, String indexName, boolean newfile, boolean temporary) {
        String srcdir = getSourceKey(source);
        if (!StringUtils.isBlank(srcdir)) {
            srcdir = "/" + srcdir;
        }

        if (newfile) {
            return new File(m_path + srcdir, indexName + "-new.gz");
        } else if (temporary) {
            return new File(m_path + srcdir, indexName + ".tmp");
        } else {
            return new File(m_path + srcdir, indexName + ".gz");
        }
    }

    public void deployIndex(final String source, final String indexName, HttpServletRequest request) {
        PeersManager peersManager = PeersManager.getInstance();
        String authCookie = null;
        if (request != null) {
            authCookie = ServletUtils.getCookie(request, LoginUtil.AUTH_COOKIE_NAME);
        }
        List<String> peers = peersManager.getActivePeers();
        LOG.INFO(this, "deployIndex: index=" + indexName + " source=" + source + " peers=" + peers
            + " authCookie=" + (authCookie != null));
        for (String peer : peers) {
            deployIndex(source, indexName, peer, authCookie);
        }
        LOG.INFO(this, "deployIndex done: index=" + indexName + " totalPeers=" + peers.size());
    }

    // Push indexes to Reparo Production for this domain (used to push from PayPal to eBay)
    public boolean push() {
        String duri = PaasContext.getProperty("indexer.push.uri");

        try {
            boolean uploaded = true;
            for (String index : INDEXES) {
                File f = getPath(getMaster(), index, false, false);
                if (f == null || !f.exists()) {
                    LOG.DEBUG(this, "Not pushing " + getMaster() + " / " + index + 
                        " index, can't build path.");
                    continue;
                }

                LOG.DEBUG(this, "Pushing index " + getMaster() + " / " + index + " to " + duri);

                String urlstr = duri + "?source=" + getMaster() + 
                    "&deploy=true&index=" + index;
                MultipartEntity entity = new MultipartEntity();
                entity.addPart("indexFile", new FileBody(f, "application/zip"));
                entity.addPart("indexName",
                    new StringBody(index, "text/plain", Charset.forName("UTF-8")));

                String tfToken = "Bearer " + DefaultPerfromRequest.getTrustFabricToken();
                String resp = NetworkUtil.perform(urlstr, entity, OpType.POST, null,
                    null, null, null, tfToken, null, NetworkUtil.POST_TIMEOUT, true);
                if (resp == null || !resp.startsWith("OK")) {
                    LOG.ERROR(this, "Failed pushing index " + index + 
                        " to " + duri + " : " + resp);
                    uploaded = false;
                }
            }
            LOG.INFO(this, "Push all indexes complete: " + uploaded);
            return uploaded;
        } catch (Exception e) {
            LOG.ERROR(this, e, "Failed push indexes to " + duri);
        }

        return false;
    }

    // Sync indexes down from Production
    public boolean syncAll( HttpServletRequest request) {
        String duri = PaasContext.getProperty("indexer.sync.uri");
        String authCookie = null;
        try {
            if (request != null) {
                authCookie = ServletUtils.getCookie(request, LoginUtil.AUTH_COOKIE_NAME);
            }
            boolean downloaded = true;
            for (String source : PaasContext.getListProperty("indexer.sources")) {
                for (String index : INDEXES) {
					if (StringUtils.equals(index, MESSAGING_INDEX)
							&& (PaasContext.isDev() || PaasContext.isStaging())) {
						continue;
					}
                    removeIndex(source, index);
                    File f = getPath(source, index, true, false);
                    if (f == null) {
                        LOG.WARN(this, "Failure syncing " + source + " / " + index + 
                            " index, can't build path.");
                        return false;
                    }

                    String tfToken = "Bearer " + DefaultPerfromRequest.getTrustFabricToken();
                    if (!NetworkUtil.download(duri + "?source=" + source + "&index=" + index,
                        f, NetworkUtil.DATA_TIMEOUT, authCookie, null,
                        tfToken)) {
                        // Ignore non-Master Diagnostics or Messaging index sync failures
                        if (!source.equalsIgnoreCase(getMaster()) || 
                            index.equals(MESSAGING_INDEX) || 
                            index.equals(DIAGNOSTICS_INDEX)) {
                            continue;
                        }
                        LOG.ERROR(this, "Failed syncing index " + source + " / " + index);
                        downloaded = false;
                    } else {
                        LOG.INFO(this, "Sync of index " + source + " / " + index + " complete.");
                    }
                }
            }

            LOG.INFO(this, "Reloading all indexes, downloaded all: " + downloaded);
            loadIndexes();
            LOG.INFO(this, "Reloaded all indexes, sync complete: " + downloaded);
            return downloaded;
        } catch (Exception e) {
            LOG.WARN(this, e, "Failed to sync indexes from production.");
        }
        return false;
    }

    public boolean syncIndex(final String source, final String index) {
        String duri = PaasContext.getProperty("indexer.sync.uri");

        try {
            boolean downloaded = true;
            removeIndex(source, index);
            File f = getPath(source, index, true, false);
            if (f == null) {
                LOG.WARN(this, "Failure syncing " + index + " index, can't build path.");
                return false;
            }

            String tfToken = "Bearer " + DefaultPerfromRequest.getTrustFabricToken();
            if (!NetworkUtil.download(duri + "?source=" + source + "&index=" + index,
                f, NetworkUtil.DATA_TIMEOUT, null, null,
                tfToken)) {
                downloaded = false;
            } else {
                LOG.INFO(this, "Sync of index " + index + " complete.");
                reloadIndex(source, index);
                LOG.INFO(this, "Reloaded , sync complete: " + index);
            }

            return true;
        } catch (Exception e) {
            LOG.WARN(this, e, "Failed to sync index from production.");
        }
        return false;
    }

    public boolean sync(final String hostname) {
        String duri = "http://" + hostname + ":8080/DownloadIndex";
        boolean good = false;
        try {
            boolean downloaded = true;
            for (String source : PaasContext.getListProperty("indexer.sources")) {
                for (String index : INDEXES) {
                	if(StringUtils.equalsIgnoreCase(ALTUS_INDEX.toString(), index)){
                		continue;
                	}
                    File f = getPath(source, index, true, false);
                    if (f == null) {
                        LOG.WARN(this, "Failure syncing " + index + " index, can't build path.");
                        good = true;
                        return false;
                    }

                    String tfToken = "Bearer " + DefaultPerfromRequest.getTrustFabricToken();
                    if (!NetworkUtil.download(duri + "?source=" + source + "&index=" + index,
                        f, NetworkUtil.DATA_TIMEOUT, null, null,
                        tfToken)) {
                        // Ignore non-Master Diagnostics or Messaging index sync failures
                        if (!source.equalsIgnoreCase(getMaster()) || 
                            index.equals(MESSAGING_INDEX) || 
                            index.equals(DIAGNOSTICS_INDEX) || index.equals(APPMON_INDEX)) {
                            continue;
                        }
                        downloaded = false;
                    } else {
                        LOG.INFO(this, "Sync of index " + index + " complete.");
                        reloadIndex(source, index);
                    }
                }
            }
            good = true;
            return downloaded;
        } catch (Throwable e) {
        	good = false;
            LOG.WARN(this, e, "Failed to sync indexes from production. Host: "+hostname);
        }  finally{
        	if(!good){
        		LOG.ERROR(this, "Finally - Failed to sync indexes from production. Host: "+hostname);
        	} else {
        		LOG.INFO(this, "Finally - Good set to true. "+hostname);
        	}
        }
        return false;
    }

    public EntityResult reports(final String source) {
        ReportsIndex reports = (ReportsIndex)getIndex(source, REPORTS_INDEX);
        if (reports == null) {
            return new EntityResult();
        }
        return new EntityResult(reports.getList());
    }

    public EntityResult tickets(final String source) {
        TicketIndex tickets = (TicketIndex)getIndex(source, TICKETS_INDEX);
        if (tickets == null) {
            return new EntityResult();
        }
        return new EntityResult(tickets.getList());
    }

    // Get the open ticket
    public Entity ticket(final String source, final String id) {
        TicketIndex tickets = (TicketIndex)getIndex(source, TICKETS_INDEX);
        if (tickets == null || StringUtils.isBlank(id)) {
            return null;
        }
        Entity entity =  tickets.get(id);
        return entity==null ? tickets.getById(id) : entity;
    }

    public EntityResult tickets(final String source, final String id, boolean open) {
        TicketIndex tickets = (TicketIndex)getIndex(source, TICKETS_INDEX);
        if (tickets == null || StringUtils.isBlank(id)) {
            return new EntityResult();
        }

        boolean bootstrap = "Bootstrap Request".equals(id);
        List<Entity> list = new ArrayList<Entity>();
        for (Entity e : tickets.getList()) {
            if (e == null) {
                    continue;
            }
            if (e.get(StateConstants.TICKET_ID) == null) {
                    LOG.ERROR(this, String.format("Index Manager: ticket id is null for %s", e.getName()));
            }
            if (open && "true".equals(e.get("resolved"))) {
                continue;
            }
            if (bootstrap) {
                if (Entity.TRACE_SERVICE.equals(e.getService()) &&
                    "Bootstrap Request".equals(e.get("type")) &&
                    "None".equals(e.get("subtype"))) {
                    list.add(e);
                }
            } else if (id.equals(e.getName())) {
                list.add(e);
            }
        }
        Collections.sort(list, new TicketComparable());
        return new EntityResult(list);
    }

    public EntityResult messages(final String source, final String id) {
        MessagingIndex messages = (MessagingIndex)getIndex(source, MESSAGING_INDEX);
        if (messages == null || StringUtils.isBlank(id)) {
            return new EntityResult();
        }
        return messages.find(id, 0, 40);
    }
    
    public EntityResult messages(final String source, final String id, final int limit) {
        MessagingIndex messages = (MessagingIndex)getIndex(source, MESSAGING_INDEX);
        if (messages == null || StringUtils.isBlank(id)) {
            return new EntityResult();
        }
        return messages.find(id, 0, limit);
    }

    public EntityResult search(final String source, final String type, 
        final String attribute, final String filter, int limit) {
        SearchIndex index = (SearchIndex)getIndex(source, TYPEAHEAD_INDEX);
        if (index == null || 
            StringUtils.isBlank(attribute) || 
            StringUtils.isBlank(filter)) {
            return new EntityResult();
        }

        EntityResult r = index.scanSearch(null, limit, type, attribute, filter);
        if (r != null) {
            r.setIndexTime(index.getIndexTime());
        }
        return r;
    }
    
    public Map<String, HashSet<Entity>> searchMultiple(final String source, final String type, 
            final String attribute, final List<String> filter) {
            SearchIndex index = (SearchIndex)getIndex(source, TYPEAHEAD_INDEX);
            if (index == null || 
                StringUtils.isBlank(attribute) || 
                filter == null || filter.size() == 0) {
                return null;
            }

            Map<String, HashSet<Entity>> r = index.scanSearchMultipleFilters(null, type, attribute, filter);
            if (r != null) {
                //r.setIndexTime(index.getIndexTime());
            	LOG.INFO(this, "Failed fetching multiple");
            }
            return r;
        }

    public EntityResult find(final String source, final String q, 
        int limit, boolean fullScan) {
        SearchIndex index = (SearchIndex)getIndex(source, TYPEAHEAD_INDEX);
        if (index == null || StringUtils.isBlank(q)) {
            return new EntityResult();
        }

        String query = null;
        String type = null;
        String attribute = null;
        String filter = null;
        if (q.trim().startsWith("app:")) {
            type = IndexManager.APPLICATION;
            query = q.substring(4);
        } else if (q.trim().startsWith("app*")) {
            type = IndexManager.APPLICATION;
            if (q.length() > 4) {
                attribute = StateConstants.HEALTHSTATUS;
                filter = q.substring(4);
            }
        } else if (q.trim().startsWith("inst:")) {
            type = IndexManager.INSTANCE;
            if (q.length() > 5) {
                query = q.substring(5);
            }
        } else if (q.trim().startsWith("inst*")) {
            type = IndexManager.INSTANCE;
            if (q.length() > 5) {
                filter = q.substring(5);
                if (Validator.isIPAddress(filter)) {
                    attribute = StateConstants.IP;
                } else if (Validator.isFQDN(filter)) {
                    attribute = StateConstants.HOSTNAME;
                } else {
                    attribute = StateConstants.ADMIN_STATUS;
                }
            }
        } else if (q.trim().startsWith("rack:")) {
            type = IndexManager.RACK;
            if (q.length() > 5) {
                query = q.substring(5);
            }
        } else if (q.trim().startsWith("rack*")) {
            type = IndexManager.RACK;
            if (q.length() > 5) {
                filter = q.substring(5);
                if (StateServerUtil.isRackstatus(filter)) {
                    attribute = StateConstants.RACKSTATUS;
                }
            }
        } else if (q.trim().startsWith("asset:")) {
            type = IndexManager.ASSET;
            if (q.length() > 6) {
                query = q.substring(6);
            }
        } else if (q.trim().startsWith("asset*")) {
            type = IndexManager.ASSET;
            if (q.length() > 6) {
                attribute = StateConstants.HEALTHSTATUS;
                filter = q.substring(6);
                if ("Unbootstrapped".equals(filter)) {
                    attribute = StateConstants.FAULTDOMAIN;
                    filter = "n/a";
                }
            }
        } else if (q.trim().startsWith("server:")) {
            type = IndexManager.SERVER;
            if (q.length() > 7) {
                query = q.substring(7);
            }
        } else if (q.trim().startsWith("server*")) {
            type = IndexManager.SERVER;
            if (q.length() > 7) {
                filter = q.substring(7);
                if (Validator.isIPAddress(filter)) {
                    attribute = StateConstants.IP;
                } else if (Validator.isFQDN(filter)) {
                    attribute = StateConstants.HOSTNAME;
                } else if (StateServerUtil.isAdminstatus(filter)) {
                    attribute = StateConstants.ADMINSTATUS;
                } else if (StateServerUtil.isAssetstatus(filter)) {
                    attribute = StateConstants.ASSETSTATUS;
                } else if (Validator.isAsset(filter)) {
                    attribute = StateConstants.ASSETID;
                } else {
                    attribute = StateConstants.HEALTHSTATUS;
                }
            }
        } else if (q.trim().startsWith("vm:")) {
            type = IndexManager.VM;
            if (q.length() > 3) {
                query = q.substring(3);
            }
        } else if (q.trim().startsWith("vm*")) {
            type = IndexManager.VM;
            if (q.length() > 3) {
                attribute = StateConstants.HEALTHSTATUS;
                filter = q.substring(3);
            }
        } else if (q.trim().startsWith("kvm:")) {
            type = IndexManager.KVM;
            if (q.length() > 4) {
                query = q.substring(4);
            }
        } else if (q.trim().startsWith("kvm*")) {
            type = IndexManager.KVM;
            if (q.length() > 4) {
                attribute = StateConstants.HEALTHSTATUS;
                filter = q.substring(4);
            }
        } else if (q.trim().startsWith("switch:")) {
            type = IndexManager.SWITCH;
            if (q.length() > 7) {
                query = q.substring(7);
            }
        } else if (q.trim().startsWith("switch*")) {
            type = IndexManager.SWITCH;
            if (q.length() > 7) {
                attribute = StateConstants.HEALTHSTATUS;
                filter = q.substring(7);
            }
        } else {
            query = q;
        }

        // Because we only look for 5000 or so matches, any time type or filter
        // is specified, use the scan search to go through all for counts
        // i.e. racl:slc would tell how my RACKs are in the SLC datacenter
        if (!StringUtils.isBlank(query) && !IndexManager.RACK.equals(type)) {
            EntityResult r = index.prefixSearch(query, limit, type, attribute, filter);
            if (r != null && r.getTotalNum() > 0) {
                r.setIndexTime(index.getIndexTime());
                return r;
            }

            if (!fullScan) {
                r.setIndexTime(index.getIndexTime());
                return r;
            }
        }
        
        EntityResult r = index.scanSearch(query, limit, type, attribute, filter);
        if (r != null) {
            r.setIndexTime(index.getIndexTime());
        }
        return r;
    }

    public Map<String, List<Entity>> getMap(final String source, final String type, final String key){
        SearchIndex index = (SearchIndex)getIndex(source, TYPEAHEAD_INDEX);
        if (index == null || StringUtils.isBlank(type) || StringUtils.isBlank(key)) {
            return null;
        }

        return index.getMap(type, key);
    }
    public List<Entity> getMessagingIndex(String master) {
		MessagingIndex in = (MessagingIndex)IndexManager.getInstance().getIndex(IndexManager.getInstance().getMaster(), MESSAGING_INDEX);
		
		return in.getIndex();
	}

	public EntityResult findVmsOnHypervisor(String hypervisor){
        EntityResult er = new EntityResult();
        List<Entity> elist = new ArrayList<Entity>();
        SearchIndex sindex = (SearchIndex) IndexManager.getInstance().getIndex(IndexManager.getInstance().getMaster(), IndexManager.TYPEAHEAD_INDEX);
         if (sindex != null && sindex.getList() != null) {
                for (Entity entity: sindex.getList()) {
                if (!IndexManager.VM.equals(entity.getType())) {
                     continue;
                 }
                if(entity.get(StateConstants.SERVERHOSTNAME).equalsIgnoreCase(hypervisor) || entity.get(StateConstants.SERVERIP).equalsIgnoreCase(hypervisor)){
                        elist.add(entity);
                }
                }
         }
         er.setResult(elist);
         return er;

    }
}
