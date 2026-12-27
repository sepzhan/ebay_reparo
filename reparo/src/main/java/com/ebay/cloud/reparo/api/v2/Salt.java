//package com.ebay.cloud.reparo.api.v2;
//
//import com.ebay.cloud.reparo.db.mongo.data.MongoSaltAuditData;
//import com.ebay.cloud.reparo.db.mongo.data.MongoSaltAuditDataDao;
//import org.springframework.http.HttpStatus;
//
//import javax.servlet.http.HttpServletRequest;
//import javax.servlet.http.HttpServletResponse;
//import javax.ws.rs.*;
//import javax.ws.rs.core.*;
//import java.util.List;
//
//@Path("/v2/salt")
//public class Salt {
//    @GET
//    @Path("/joblist/{delay}")
//    @Produces(MediaType.APPLICATION_JSON)
//    public Response schedulePowerReading (@PathParam("delay") int delay,
//                                          @QueryParam("output")String output,
//                                          @QueryParam("callback") String callback,
//                                          @Context final HttpHeaders headers,
//                                          @Context HttpServletRequest request,
//                                          @Context HttpServletResponse response,
//                                          @Context final UriInfo uriInfo){
//
//        List<MongoSaltAuditData> jobList = MongoSaltAuditDataDao.getInstance().readJobs(delay);
//        return Response.status(HttpStatus.OK.value()).entity(jobList).build();
//    }
//}
