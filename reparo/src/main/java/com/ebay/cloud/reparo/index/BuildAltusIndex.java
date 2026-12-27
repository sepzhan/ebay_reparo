package com.ebay.cloud.reparo.index;

import java.io.File;
import java.io.FileOutputStream;
import java.io.OutputStream;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.zip.GZIPOutputStream;
import org.apache.commons.lang.StringUtils;
import com.ebay.cloud.reparo.altus.LiveVMs;
import com.ebay.cloud.reparo.api.data.Entity;
import com.ebay.cloud.reparo.api.data.EntityResult;
import com.ebay.cloud.reparo.config.PaasContext;
import com.ebay.cloud.reparo.jobs.EmailNotify;
import com.ebay.cloud.reparo.messaging.MessagingManager;
import com.ebay.cloud.reparo.stateserver.StateConstants;
import com.ebay.cloud.reparo.util.LOG;
import com.ebay.cloud.reparo.util.NetworkUtil;
import com.ebay.cloud.reparo.util.NetworkUtil.NetworkResponse;
import com.google.gson.Gson;

public class BuildAltusIndex extends Task implements Runnable {
	private static Map<String, Entity> m_altusMap;
	public static final String UNKNOWN = "n/a";
	public static final String ALTUS = "A";
	
	public static final String[] FORMATS = {
		"INDEXER Altus label A|label|pingstatus|daysDown"
	};
	
	public BuildAltusIndex() {
		super(IndexManager.ALTUS_INDEX, "Altus Index");
	}
	
	@Override
	public boolean build() {
		IndexManager indexManager = IndexManager.getInstance();
		AltusIndex aindex = (AltusIndex) indexManager.getIndex(indexManager.getMaster(),
            IndexManager.ALTUS_INDEX);
		if (aindex != null) {
			m_altusMap = aindex.getMap();
		}
		OutputStream out = null;
		try {
			File src = indexManager.getPath(indexManager.getMaster(), 
					IndexManager.ALTUS_INDEX, false, true);
			File dst = indexManager.getPath(indexManager.getMaster(), 
					IndexManager.ALTUS_INDEX, true, false);
			out = new GZIPOutputStream(new FileOutputStream(src));
			LoadUtil.headers(out, IndexManager.ALTUS_INDEX, FORMATS);
			
			if (!buildAltus(out)) {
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
			LOG.INFO(this, "Altus Index file location - " + dst);
			boolean reloaded = indexManager.reloadIndex(indexManager.getMaster(), 
					IndexManager.ALTUS_INDEX);
			LOG.INFO(this, "Altus Index reloaded - " + reloaded);
			if (reloaded) {
				LOG.INFO(this, "AltusIndex reloaded, now deploying index");
                indexManager.deployIndex(indexManager.getMaster(), 
                    IndexManager.ALTUS_INDEX, null);
                LOG.INFO(this, "deploying altus index complete, now executing email notification");
				notifyReclaimableVMs(indexManager.getMaster());
				LOG.INFO(this, "Email notification complete for altus");
			}
			return reloaded;
			
		} catch (Exception e) {
			LOG.ERROR(this, e, "Failure building altus index");
			MessagingManager.getInstance().send(MessagingManager.CATEGORY.status, 
					MessagingManager.TYPE.SYSTEM, PaasContext.getHostname(), 
					"altus index failed", 
					PaasContext.getProperty("indexmanager.autorun.username", "_REPARO_ADMIN"));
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
	
	private boolean buildAltus(final OutputStream out) throws Exception {
		ExecutorService executor = PaasContext.newFixedThreadPool(5, 30000);
		Collection<Callable<Boolean>> tasks = new ArrayList<Callable<Boolean>>();
		
		try {
			EntityResult r = readLiveVMs();
			if (r == null) {
				return false;
			}
			if (r != null && r.getTotalNum() > 0) {
				for (final Entity e : r.getResult()) {
					if (isCancelled()) {
						break;
					}
					tasks.add(new Callable<Boolean>() {
						public Boolean call() throws Exception {
							return new Boolean(indexAltusProvisionedVms(out, e));
						}
					});
				}
			}
			
			LOG.INFO(this, "Altus Index initiated.");
			List<Future<Boolean>> results = executor.invokeAll(tasks, 8, TimeUnit.HOURS);
            executor.shutdown();
            for (Future<Boolean> f : results) {
            	if (!f.get()) {
            		LOG.INFO(this, "Altus Index build failed");
            		return false;
            	}
            }
		} finally {
			executor.shutdownNow();
		}
		LOG.INFO(this, "Altus Index build complete.");
		return true;
	}
	
	private boolean indexAltusProvisionedVms(OutputStream out, Entity e) {
		try {
			StringBuilder buf = new StringBuilder();
			buf.append(e.getName()).append('|');
			//addAttribute(buf, e, StateConstants.LABEL);
			//e.set(StateConstants.IP, e.getName());
			
			boolean ping = NetworkUtil.ping(e.getName());
			e.set(StateConstants.PINGSTATUS, String.valueOf(ping));
			addAttribute(buf, e, StateConstants.PINGSTATUS);
			int daysdown = getDaysDown(e);
			e.set(StateConstants.DAYS_DOWN, Integer.toString(daysdown));
			addAttribute(buf, e, StateConstants.DAYS_DOWN);
			synchronized(out) {
				out.write(ALTUS.getBytes());
				out.write('|');
				out.write(buf.toString().getBytes());
				out.write('\n');
			}
			LOG.DEBUG(this, "Indexing Altus Provisioned VMS: " + e.getName());
			return true;
		} catch (Exception ex) {
			LOG.ERROR(this, ex, "Failure indexing Altus provisioned vms");
		}
		return false;
	}
	
    private void addAttribute(final StringBuilder buf, final Entity e, final String name) {
        String val = e.get(name);
        if (StringUtils.isBlank(val) || "null".equals(val)) {
            val = UNKNOWN;
        } 
        buf.append(val.replace('|', '.').trim()).append('|');
    }
	
	private int getDaysDown(Entity vm) {
        int daysDown = 0;
        if (m_altusMap != null && 
            "false".equals(vm.get(StateConstants.PINGSTATUS))) {
            String name = vm.getName();
            if (!StringUtils.isBlank(name)) {
                Entity e = m_altusMap.get(name);
                if (e != null) {
                    String dDown = e.get(StateConstants.DAYS_DOWN);
                    if (dDown != null) {
                        daysDown = Integer.parseInt(dDown);
                        daysDown++;
                    } else {
                        daysDown = 1;
                    }
                } else {
                    daysDown = 1;
                }
            }
        }
        return daysDown;
    }
	
	public static void notifyReclaimableVMs(String source) {
		LOG.INFO(BuildAltusIndex.class, "Inside notify reclaimable vms");
		IndexManager indexManager = IndexManager.getInstance();
		AltusIndex aindex = (AltusIndex)indexManager.getIndex(source, IndexManager.ALTUS_INDEX);
		if (aindex == null || aindex.getMap() == null) {
			return;
		}
		
		List<String> reclaimVMList = new ArrayList<String>();
		int reclaimableCount = 0;
		int daysdown = 0;
		for (Entity entity : aindex.getEntities().getResult()) {
			if ( "false".equalsIgnoreCase(entity.get(StateConstants.PINGSTATUS))) {
				if (entity.contains(StateConstants.DAYS_DOWN)) {
					daysdown = Integer.parseInt(entity.get(StateConstants.DAYS_DOWN));
					if (daysdown >= 3) {
						reclaimableCount++;
						reclaimVMList.add(entity.getName());
					}
				}
			}
		}
		LOG.DEBUG(AltusIndex.class, "Altus Provisioned VM Reclaimable Count : " + reclaimableCount);
		if (reclaimableCount > 0) {
			String email = PaasContext.getProperty("altus.reclaim.emailnotify", "sganti@ebay.com");
			LOG.INFO(BuildAltusIndex.class, "Email notification sent to following - " + PaasContext.getProperty("altus.reclaim.emailnotify"));
			StringBuilder emailBody = new StringBuilder();
			emailBody.append("Per PaaS team's request, Reparo pings all the VMs listed on - https://altus-api.stratus.dev.ebay.com/api/v2/vms/alive daily. If" +
					" the VM is not pingable for 3 days, we identify it as the reclaimable lead. PaaS team will utilize this report to take the reclamation actions.");
			emailBody.append("<br><br>");
			emailBody.append("Here's the report:");
			emailBody.append("<br><br>");
			emailBody.append("<b> Number of VMs reclaimable : " + reclaimableCount + "</b>");
			emailBody.append("<br><br>");
			emailBody.append("Please click the link to see VM details - https://reparo.stratus.ebay.com/reparo/search/altusvms");
			if (StringUtils.isNotBlank(email)) {
				LOG.INFO(BuildAltusIndex.class, "Inside email notification");
				EmailNotify.notifyAltus(emailBody.toString(), email, reclaimableCount);
			} else {
				LOG.INFO(BuildAltusIndex.class, "Missed email notification");
			}
		}
	}
	
	public EntityResult readLiveVMs() {
        try {
            final String url = PaasContext.getProperty("altus.rest.uri");
            LOG.DEBUG(this, "altus rest uri : " + url);
            NetworkResponse resp = NetworkUtil.performPhantom(url, null,
                NetworkUtil.OpType.GET, null, NetworkUtil.DATA_TIMEOUT);
            if (resp == null || resp.getStatusCode() != 200) {
                LOG.ERROR(this, "Failed reading altus live vms "  + resp);
                return null;
            }
            Gson gson = new Gson();
            LiveVMs allvms = gson.fromJson(resp.getBody(), LiveVMs.class);
            return allvms.getResult();
        } catch (Exception e) {
            LOG.WARN(this, e, "Failure retrieving Altus Live VMs.");
        }
        return null;
    }
}
