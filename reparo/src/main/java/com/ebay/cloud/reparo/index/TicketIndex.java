package com.ebay.cloud.reparo.index;

import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;

import org.apache.commons.lang.StringUtils;

import com.ebay.cloud.reparo.api.data.Entity;
import com.ebay.cloud.reparo.api.data.EntityResult;
import com.ebay.cloud.reparo.snow.SnowClient;
import com.ebay.cloud.reparo.stateserver.StateConstants;
import com.ebay.cloud.reparo.util.LOG;

final public class TicketIndex extends Index {
    private final Map<String, Entity> m_open;
    private final Map<String, Entity> m_open_byId = new HashMap<String, Entity>();
    private final List<Entity> m_tickets;

    public TicketIndex(final long indexTime, final Map<String, Entity> open, 
        final List<Entity> tickets, final String description) {
        super(indexTime, IndexManager.TICKETS_INDEX, description, tickets.size());
        this.m_open = open;
        this.m_tickets = tickets;
        if (open!=null && !open.isEmpty()) {
        		Iterator<String> it = open.keySet().iterator();
        		while (it.hasNext()) {
        			String key = it.next();
        			Entity ticket = open.get(key);
        			if (ticket.contains(StateConstants.TICKET_ID)) {
        				String id = ticket.get(StateConstants.TICKET_ID);
        				m_open_byId.put(id, ticket);
        			}
        		}
        }
    }

    public Entity get(final String assetid) {
        return m_open.get(assetid);
    }
    
    public Entity getById(final String ticketId) {
    		return m_open_byId.get(ticketId);
    }

    public Map<String, Entity> getMap() {
        return m_open;
    }

    public List<Entity> getList() {
        return m_tickets;
    }

    public void clear(final String attribute) {
        if (m_tickets == null) {
            return;
        }
        for (Entity e : m_tickets) {
            e.remove(attribute);
        }
    }

    public void postLoadUpdate(IndexManager indexManager, final String source) {
        if ((m_tickets == null) || 
            (m_open == null) ||
            !indexManager.hasIndex(source, IndexManager.TYPEAHEAD_INDEX)) {
            LOG.DEBUG(this, "UpdateTickets exiting...");
            return;
        }

        SearchIndex sindex = (SearchIndex)indexManager.getIndex(source,
            IndexManager.TYPEAHEAD_INDEX);
        if (sindex != null) {
            sindex.clearTickets();
        }

        // Update the Search index with any tickets found
        for (Entity e : m_open.values()) {
            String ticketid = e.get(StateConstants.ID);
            if (!StringUtils.isBlank(ticketid)) {
            	String pendingon = e.get("pendingon");
            	if(StringUtils.isNotBlank(pendingon)) {
            		e.set("pending_on", pendingon);
            	}
            	String created = e.get("created");
            	if(StringUtils.isNotBlank(created)) {
            		e.set("create_timestamp", created);
            	}
            	String status = e.get("status");
            	if(StringUtils.isNotBlank(status)) {
            		e.set("sysadminservice_status", status);
            	}
            	String requester = e.get("requester");
            	if(StringUtils.isNotBlank(requester)) {
            		e.set("requester_login", requester);
            	}
                boolean found = false;
                EntityResult r = indexManager.find(source, e.getName().toLowerCase(), 1, false);
                if (r != null && r.getResult() != null) {
                    for (Entity s : r.getResult()) {
                        found = true;
                        s.set(StateConstants.TICKET, ticketid);
                        s.set(StateConstants.SNOW_WFINC_SCTASKID, e.get("sctask_number"));
                        s.set(StateConstants.TICKETTYPE, e.get("tickettypes"));
                        if (IndexManager.ASSET.equals(s.getType())) {
                            e.set(StateConstants.HEALTHSTATUS, s.get(StateConstants.HEALTHSTATUS));
                            // Associate the Asset Fault with the ticket
                            if (s.contains(StateConstants.FAULT) &&
                                s.contains(StateConstants.FAULTCODE)) {
                                e.set(StateConstants.FAULT, s.get(StateConstants.FAULT));
                            }
                        }
                    }
                }
                if (!found) {
                    LOG.DEBUG(this, "Index of " + e.getName() +
                        " not found for ticket " + ticketid);
                }
            }
        }
        
     // Update the ticket index with RR-Label from searchindex
        for (Entity e : m_tickets) {
            String ticketid = e.get(StateConstants.ID);
            if (!StringUtils.isBlank(ticketid)) {
                boolean found = false;
                EntityResult r = indexManager.find(source, e.getName().toLowerCase(), 1, false);
                if (r != null && r.getResult() != null) {
                    for (Entity s : r.getResult()) {
                    	found = true;
                        if (IndexManager.ASSET.equals(s.getType())) {
                            if (s.contains(StateConstants.RESERVED_RESOURCE)) {
                            	e.set(StateConstants.RESERVED_RESOURCE, s.get(StateConstants.RESERVED_RESOURCE));
                            }
                        } else if (IndexManager.RACK.equals(s.getType())) {
                        	e.set(StateConstants.RESERVED_RESOURCE, "n/a");
                        }
                    }
                }
                if (!found) {
                    LOG.DEBUG(this, "Index of " + e.getName() +
                        " not found for ticket " + ticketid);
                }
            }
        }
        
        LOG.INFO(this, "Tickets index post load update complete.");
    }
    
    
    public void refreshAssetTickets(IndexManager indexManager, final String assetId, final int days) {
    	try {
	    	if(m_open!=null) {
	    		m_open.remove(assetId);
	    	}
	    	if(m_tickets!=null) {
	    		for (Iterator<Entity> i = m_tickets.iterator(); i.hasNext();) {
	    			Entity e = i.next();
	    	        if (StringUtils.equalsIgnoreCase(e.getName(), assetId)) {
	    	            i.remove();
	    	        }
	    	    }
	    	}
	        SearchIndex sindex = (SearchIndex)indexManager.getIndex(indexManager.getMaster(),
	            IndexManager.TYPEAHEAD_INDEX);
	        if (sindex != null) {
	            sindex.clearTicketsByAssetId(assetId);
	        }
	        
	        
	        List<Entity> list = SnowClient.getService().queryBreakfixTicketByAssetId(assetId, days);
			if(list!=null && list.size()>0) {
				for(Entity e : list) {
					String ticketid = e.get(StateConstants.ID);
		            if (!StringUtils.isBlank(ticketid)) {
		            	String pendingon = e.get("pendingon");
		            	if(StringUtils.isNotBlank(pendingon)) {
		            		e.set("pending_on", pendingon);
		            	}
		            	String created = e.get("created");
		            	if(StringUtils.isNotBlank(created)) {
		            		e.set("create_timestamp", created);
		            	}
		            	String status = e.get("status");
		            	if(StringUtils.isNotBlank(status)) {
		            		e.set("sysadminservice_status", status);
		            	}
		            	String requester = e.get("requester");
		            	if(StringUtils.isNotBlank(requester)) {
		            		e.set("requester_login", requester);
		            	}
		                EntityResult r = indexManager.find(indexManager.getMaster(), e.getName().toLowerCase(), 1, false);
		                if (r != null && r.getResult() != null) {
		                    for (Entity s : r.getResult()) {
		                        s.set(StateConstants.TICKET, ticketid);
		                        s.set(StateConstants.TICKETTYPE, e.get("tickettypes"));
		                        if (IndexManager.ASSET.equals(s.getType())) {
		                            e.set(StateConstants.HEALTHSTATUS, s.get(StateConstants.HEALTHSTATUS));
		                            // Associate the Asset Fault with the ticket
		                            if (s.contains(StateConstants.FAULT) &&
		                                s.contains(StateConstants.FAULTCODE)) {
		                                e.set(StateConstants.FAULT, s.get(StateConstants.FAULT));
		                            }
		                            if (s.contains(StateConstants.RESERVED_RESOURCE)) {
		                            	e.set(StateConstants.RESERVED_RESOURCE, s.get(StateConstants.RESERVED_RESOURCE));
		                            }
		                        }
		                    }
		                }
		                m_tickets.add(e);
		                boolean resolved = Boolean.parseBoolean(e.get("resolved"));
		                if (!resolved) {
		                    // Save the SASRV as the primar open ticket
		                    if (!m_open.containsKey(e.getName())) {
		                        enhanceTicket(e, m_open.get(e.getName()));
		                        m_open.put(e.getName(), e);
		                    } else {
		                        enhanceTicket(m_open.get(e.getName()), e);
		                    }
		                } 
		            }
				}
			}

            List<Entity> siteTicketList = SnowClient.getService().querySiteTicketByAssetId(assetId, days);
            if(siteTicketList!=null && siteTicketList.size()>0) {
                for(Entity e : siteTicketList) {
                    m_tickets.add(e);
                }
            }
    	}catch(Throwable ignore) {}
        
    }

    public static boolean hasTicketType(final Entity e, final String tickettype) {
        final String ttype = e.get(StateConstants.TICKETTYPE);
        if (StringUtils.isBlank(ttype) || ttype.indexOf(tickettype) < 0) {
            return false;
        }
        return true;
    }
    
    private static void enhanceTicket(final Entity dst, final Entity src) {
        if (dst == null) {
            return;
        }

        if (!dst.contains("tickettypes")) {
            dst.set("tickettypes", dst.get(StateConstants.TICKETTYPE));
        }

        if (src == null) {
            return;
        }

        // Already has ticket details
        final String dtype = dst.get("tickettypes");
        final String stype = src.get(StateConstants.TICKETTYPE);
        if (StringUtils.isBlank(stype) || StringUtils.isBlank(dtype) || 
            dtype.indexOf(stype) >= 0) {
            return;
        }

        dst.set("tickettypes", dtype + "," + stype);
    }
} 
