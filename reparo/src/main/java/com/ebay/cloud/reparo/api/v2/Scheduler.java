package com.ebay.cloud.reparo.api.v2;

import java.util.ArrayList;
import java.util.List;

import javax.servlet.http.HttpServletRequest;
import javax.ws.rs.GET;
import javax.ws.rs.Path;
import javax.ws.rs.Produces;
import javax.ws.rs.core.Context;
import javax.ws.rs.core.HttpHeaders;
import javax.ws.rs.core.MediaType;
import javax.ws.rs.core.Response;

import com.ebay.cloud.reparo.api.data.Entity;
import com.ebay.cloud.reparo.api.data.EntityResponse;
import com.ebay.cloud.reparo.api.data.EntityResult;
import com.ebay.cloud.reparo.api.data.PaasStatus;
import com.ebay.cloud.reparo.scheduler.LocalSchedulerMonitoring;
import net.sf.json.JSONArray;
import net.sf.json.JSONObject;

@Path("/v2/scheduler")
public class Scheduler {
    @GET
    @Path("/jobmetrics")
    @Produces(MediaType.APPLICATION_JSON)
    public Response getJobMetrics(@Context HttpServletRequest request, @Context HttpHeaders headers) {
        EntityResponse response = new EntityResponse("JobMetrics", "JobMetrics", null, headers, request);
        if (!response.hasPermission(request, true)) {
            return response.finish("json", null, null);
        }
        List<Entity> entities = new ArrayList<>();
        long startTime = System.currentTimeMillis();
        EntityResult result = new EntityResult();

        try {
            JSONObject instanceJobMetrics = LocalSchedulerMonitoring.getAllInstanceJobMetrics(null, false);
            result.setMetadata("Time taken for querying instanceJobMetrics", Long.valueOf(System.currentTimeMillis() - startTime).toString());

            JSONArray instanceJobSummary = instanceJobMetrics.getJSONArray("instanceJobSummary");
            result.setMetadata("Time taken for querying instanceJobSummary", Long.valueOf(System.currentTimeMillis() - startTime).toString());

            for (int i = 0; i < instanceJobSummary.size(); i++) {
                JSONObject instance = instanceJobSummary.getJSONObject(i);
                String instanceId = instance.getString("id");
                JSONObject schedulerMetrics = instance.getJSONObject("scheduler");

                Entity entity = new Entity("Jobs", "Metrics", instanceId);
                entity.set(instanceId, schedulerMetrics.toString());
                entities.add(entity);
            }
            result.setMetadata("Time taken for traversal instanceJobSummary", Long.valueOf(System.currentTimeMillis() - startTime).toString());
            result.setResult(entities);
            response.setResult(result);
            response.getStatus().setStatusCode(PaasStatus.OK);

        } catch (Exception e) {
            response.getStatus().setStatusCode(PaasStatus.ERROR);
            response.setStatusMessage(PaasStatus.ERROR, e.getMessage());
        }

        return response.finish("json", null, null);
    }
}

