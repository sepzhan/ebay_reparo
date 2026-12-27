package com.ebay.cloud.reparo.api.v2;

import javax.servlet.http.HttpServletRequest;
import javax.ws.rs.GET;
import javax.ws.rs.Path;
import javax.ws.rs.Produces;
import javax.ws.rs.QueryParam;
import javax.ws.rs.core.Context;
import javax.ws.rs.core.HttpHeaders;
import javax.ws.rs.core.Response;
import javax.ws.rs.core.UriInfo;

import com.ebay.cloud.reparo.api.data.Entity;
import com.ebay.cloud.reparo.api.data.EntityResponse;
import com.ebay.cloud.reparo.api.data.EntityResult;
import com.ebay.cloud.reparo.api.data.PaasStatus;
import com.ebay.cloud.reparo.index.IndexManager;
import com.ebay.cloud.reparo.workflow.util.JacksonUtil;
import com.ebay.cloud.reparo.index.Task;
import com.ebay.cloud.reparo.index.Index;
import java.util.ArrayList;
import java.util.List;


@Path("/v2/indexes")
public class Indexes {
    @GET
    @Path("")
    @Produces("application/json")
    public Response indexes(@QueryParam("page") String page, @QueryParam("output") String output,
                            @QueryParam("callback") String callback, @Context HttpHeaders headers, @Context HttpServletRequest request,
                            @Context UriInfo uriInfo) {
        EntityResponse r = new EntityResponse("Indexes", "Indexes", uriInfo, headers, request);
        if (!r.hasPermission(request, true)) {
            return r.finish("json", callback, null);
        }
        EntityResult result = new EntityResult();
        long startTime = System.currentTimeMillis();
        try {
            if (hasIndexAction(request) && !r.hasPermission(request, false, true)) {
                return r.finish("json", callback, null);
            }

            IndexManager indexManager = IndexManager.getInstance();

            // Handle deploy
            String deploy = request.getParameter("deploy");
            if (deploy != null) {
                indexManager.deployIndex(indexManager.getMaster(), deploy, request);
                r.setStatusMessage(PaasStatus.OK, "Deployed index " + deploy + " to all peers.");
            }
            result.setMetadata("Time taken for get deploy", Long.valueOf(System.currentTimeMillis() - startTime).toString());

            // Handle sync
            String sync = request.getParameter("sync");
            if (sync != null) {
                if (!indexManager.syncAll(request)) {
                    r.setStatusMessage(PaasStatus.ERROR, "Failed to sync all indexes from production.");
                } else {
                    r.setStatusMessage(PaasStatus.OK, "Synced indexes from production.");
                }
            }
            result.setMetadata("Time taken for get sync", Long.valueOf(System.currentTimeMillis() - startTime).toString());

            // Handle push
            String push = request.getParameter("push");
            if (push != null) {
                if (!indexManager.push()) {
                    r.setStatusMessage(PaasStatus.ERROR, "Failed to push all indexes to production.");
                } else {
                    r.setStatusMessage(PaasStatus.OK, "Pushed indexes to production.");
                }
            }
            result.setMetadata("Time taken for get push", Long.valueOf(System.currentTimeMillis() - startTime).toString());

            // Handle cancel
            String cancel = request.getParameter("cancel");
            if (cancel != null) {
                Task task = indexManager.getTask(cancel);
                if (task != null) {
                    task.cancel();
                    r.setStatusMessage(PaasStatus.OK, "Cancelled index " + cancel + " rebuild.");
                }
            }
            result.setMetadata("Time taken for get cancel", Long.valueOf(System.currentTimeMillis() - startTime).toString());

            // Handle run
            String run = request.getParameter("run");
            if (run != null) {
                Task task = indexManager.getTask(run);
                if (task != null) {
                    task.execute((Runnable)task, true);
                    r.setStatusMessage(PaasStatus.OK, "Kicked off index " + run + " rebuild and deploy.");
                }
            }
            result.setMetadata("Time taken for get run", Long.valueOf(System.currentTimeMillis() - startTime).toString());

            // Handle reload
            String reload = request.getParameter("reload");
            if (reload != null) {
                indexManager.reloadIndex(indexManager.getMaster(), reload);
                r.setStatusMessage(PaasStatus.OK, "Reloaded index " + reload + ".");
            }
            result.setMetadata("Time taken for get reload", Long.valueOf(System.currentTimeMillis() - startTime).toString());

            List<Entity> entities = new ArrayList<>();
            for (String iname : IndexManager.INDEXES) {
                Task itask = indexManager.getTask(iname);
                Index index = indexManager.getIndex(indexManager.getMaster(), iname);
                if (itask == null) {
                    continue;
                }

                Entity entity = new Entity("IndexInfo", iname, "IndexInfo");
                entity.set("name", iname);
                entity.set("status", itask.getInfo());
                entity.set("description", itask.getDescription());
                entity.set("isRunning", String.valueOf(itask.isRunning()));
                entity.set("master", IndexManager.getMaster());

                if (itask.hasRun()) {
                    if (itask.getStartTime() != null) {
                        entity.set("startTime", itask.getStartTime().toString());
                    }
                    if (itask.getCompletedTime() != null) {
                        entity.set("completedTime", itask.getCompletedTime().toString());
                    }
                    if (itask.getCancelledTime() != null) {
                        entity.set("cancelledTime", itask.getCancelledTime().toString());
                    }
                    if (itask.getDuration() > 0) {
                        entity.set("duration", String.valueOf(itask.getDuration()));
                    }
                }

                if (index != null) {
                    entity.set("loaded", "true");
                    entity.set("numNodes", String.valueOf(index.numNodes()));
                    entity.set("indexTime", String.valueOf(index.getIndexTime()));
                } else {
                    entity.set("loaded", "false");
                }
                entities.add(entity);
            }
            result.setMetadata("Time taken for traversal IndexManager", Long.valueOf(System.currentTimeMillis() - startTime).toString());

            result.setResult(entities);
            r.setResult(result);
            r.getStatus().setStatusCode(PaasStatus.OK);
        } catch (Exception e) {
            r.getStatus().setStatusCode(PaasStatus.ERROR);
            r.setStatusMessage(PaasStatus.ERROR, e.getMessage());
        }

        r.setLabel("Indexes");
        return r.finish("json", callback, null);
    }

    private boolean hasIndexAction(HttpServletRequest request) {
        return request.getParameter("deploy") != null
                || request.getParameter("sync") != null
                || request.getParameter("push") != null
                || request.getParameter("cancel") != null
                || request.getParameter("run") != null
                || request.getParameter("reload") != null;
    }
}
