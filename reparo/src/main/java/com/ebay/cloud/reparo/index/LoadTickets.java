package com.ebay.cloud.reparo.index;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileInputStream;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.net.URLEncoder;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.HashMap;
import java.util.zip.GZIPInputStream;

import org.apache.commons.lang.StringUtils;

import com.ebay.cloud.reparo.api.data.Entity;
import com.ebay.cloud.reparo.config.PaasContext;
import com.ebay.cloud.reparo.stateserver.StateConstants;
import com.ebay.cloud.reparo.util.DateUtil;
import com.ebay.cloud.reparo.util.LOG;

/*
** Load the index for Tickets into a hash map.
*/
public class LoadTickets {

    public static Index load(IndexManager indexManager, final String source) {
        File tprimary = indexManager.getPath(source, IndexManager.TICKETS_INDEX, false, false);
        File tnew = indexManager.getPath(source, IndexManager.TICKETS_INDEX, true, false);
        if (tnew.exists()) {
            Index i = load(tnew);
            if (i != null) {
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
        List<Entity> tickets = LoadUtil.load(src, BuildTickets.FORMATS, 9);
        if (tickets != null) {
            Map<String, Entity> open = new HashMap<String, Entity>(); 
            for (Entity ticket : tickets) {
                final String status = ticket.get("status");
                boolean resolved = ("Resolved".equals(status) ||
                    "Closed".equals(status) || "Cancelled".equals(status));
                String date = ticket.get("date");
                if (!StringUtils.isBlank(date)) {
                    int pos = date.indexOf(' ');
                    if (pos > 0) {
                        date = date.substring(0, pos);
                    }
                }
                ticket.set("date", date);
                if (Entity.SNOW_SERVICE.equals(ticket.getService()) || Entity.TRACE_SERVICE.equals(ticket.getService())) {
                	//remove empty resolution field for trace ticket
                	if ("".equals(ticket.get("resolution"))) {
						ticket.remove("resolution");
					}
                    // Ignore Failure subtypes for purposes of master failure codes
                    if ("Bootstrap Request".equals(ticket.get("type")) &&
                        !"None".equals(ticket.get("subtype"))) {
                        resolved = true;
                    }
                    int cdays = -(PaasContext.getIntProperty("trace.sla.days", 7));
                    if ("Bootstrap Request".equals(ticket.get("type")) &&
                        "None".equals(ticket.get("subtype"))) {
                        cdays = -(PaasContext.getIntProperty("trace.bootstrap.days", 14));
                    }
                    String created = DateUtil.dayChange(ticket.get("date"), cdays);

                    String completed = ticket.get("completed");
                    if (resolved && !StringUtils.isBlank(completed)) {
                        if (DateUtil.daysBetween(completed, created) > 0) {
                            created = completed;
                        }
                    }
                    if (!StringUtils.isBlank(created)) {
                        int pos = created.indexOf(' ');
                        if (pos > 0) {
                            created = created.substring(0, pos);
                        }
                    }
                    ticket.set("created", created);

                    if ("Bootstrap Request".equals(ticket.get("type")) &&
                        "None".equals(ticket.get("subtype"))) {
                        String datedue = ticket.get("datedue");
                        if (!StringUtils.isBlank(datedue)) {
                            int pos = datedue.indexOf(' ');
                            if (pos > 0) {
                                datedue = datedue.substring(0, pos);
                                ticket.set("date", datedue);
                            }
                        }
                    }
                }
                ticket.set("resolved", Boolean.toString(resolved));
                ticket.set("outofsla", Boolean.toString(!resolved && DateUtil.daysBefore(ticket.get("date")) > 0));
                ticket.set("filtertype", ticket.getService() + (resolved ? "Closed" : "Open"));
                if (!resolved) {
                    // Save the SASRV as the primar open ticket
                    if (!open.containsKey(ticket.getName()) ||
                        Entity.TRACE_SERVICE.equals(ticket.getService()) || Entity.SNOW_SERVICE.equals(ticket.getService())) {
                        enhanceTicket(ticket, open.get(ticket.getName()));
                        open.put(ticket.getName(), ticket);
                    } else {
                        enhanceTicket(open.get(ticket.getName()), ticket);
                    }
                } else {
                    String closedate = null;
                    if (Entity.TRACE_SERVICE.equals(ticket.getService()) || Entity.SNOW_SERVICE.equals(ticket.getService())) {
                        closedate = ticket.get("completed");
                    } else {
                        closedate = ticket.get("updated");
                    }
                    if (!StringUtils.isBlank(closedate)) {
                        int pos = closedate.indexOf(' ');
                        if (pos > 0) {
                            closedate = closedate.substring(0, pos);
                        }
                    }

                    ticket.set("closedate", closedate);
                    ticket.set("duration", Integer.toString(DateUtil.daysBetween(ticket.get("created"), closedate) + 1));
                }
            }

            return new TicketIndex(src.lastModified(), open, tickets,
                src.getName() + " indexed " + DateUtil.format(src.lastModified()));
        }

        return null;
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
