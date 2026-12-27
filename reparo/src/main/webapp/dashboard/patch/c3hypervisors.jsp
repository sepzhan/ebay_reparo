<%@page import="org.apache.commons.lang.StringUtils" %>
<%@page import="com.ebay.cloud.reparo.api.data.Entity" %>
<%@page import="com.ebay.cloud.reparo.api.data.EntityResult" %>
<%@page import="com.ebay.cloud.reparo.api.data.EntityResponse" %>
<%@page import="com.ebay.cloud.reparo.stateserver.StateServer" %>
<%@page import="com.ebay.cloud.reparo.stateserver.StateConstants" %>
<%@page import="com.ebay.cloud.reparo.util.DateUtil" %>
<%@page import="com.ebay.cloud.reparo.util.ServletUtils" %>
<%@page import="com.ebay.cloud.reparo.patch.PatchBatch" %>
<%@page import="com.ebay.cloud.reparo.patch.PatchPool" %>
<%@page import="com.ebay.cloud.reparo.patch.PatchHypervisor" %>
<%@page import="java.util.Collection" %>
<%@page import="java.util.List" %>

<jsp:include page="../../header.jsp"/>
<jsp:include page="../navbar.jsp">
    <jsp:param name="header" value="techrefreshvms" />
</jsp:include>
	
 <h3>C3 Hypervisor Patch Batch Details</h3>
 
<div class="resultdata">
<%
EntityResponse it = (EntityResponse)pageContext.findAttribute("it");
EntityResult result = (it == null)? null : it.getResult();
Entity metaData=(result==null)?null:result.getMetadata();
String az=(metaData.get("az")==null)?"":metaData.get("az");
String batchSize=(metaData.get("batchSize")==null)?"":metaData.get("batchSize");
String threshold=(metaData.get("threshold")==null)?"":metaData.get("threshold");
double thresholdDouble=new Double(threshold);

List<PatchBatch> batches=(List<PatchBatch>)request.getAttribute("batches");
int totalHypervisors=0;

if (batches != null) {%>
<UL class="inline">
<li>AZ:<%=az%></li>
<li>Max number of hypervisor per batch:<%=batchSize%><li>
<li>Pool Threshold:<%=threshold%></li>
</UL>
    <%
        int i=0;
    	for (PatchBatch batch : batches) {
    		Collection<PatchPool> pools= batch.getPoolMap().values();
    		List<PatchHypervisor> hvs=batch.getHypervisors();
    		totalHypervisors+=hvs.size();
    %>
         <table id="myTable" class="tablesorter table table-bordered table-condensed">
    <thead>
    	<tr>
    	    <th>Num</th>
    		<th>Production Impact</th>
    		<th>AZ</th>
    		<th>Number of Hypervisors</th>
    		<th>Number of VMs</th>
    		<th>Number of Functions</th>
    		<th>Number of DB Clusters</th>
    		<th>Number of Standalones</th>
    	</tr>
    </thead>
     <tbody>
        <tr>
        <td>
        	<%=++i%>
        </td>
        <td><%=batch.isProductionImpact()%></td>
        <td><%=batch.getAz()%></td>
        <td><%=batch.getNumOfHypervisor()%></td>
        <td><%=batch.getNumOfVm()%></td>
        <td><%=batch.getNumOfFunction()%></td>
        <td><%=batch.getNumOfDbCluster()%></td>
        <td><%=batch.getNumOfStandalone()%></td>
         </tr>
        <tr>
        <td  colspan="8">
        <table class="table table-striped table-condensed">
    		<thead>
    		<tr>
    	    <th>Pool Type</th>
    		<th>Pool Name</th>
    		<th>Pool arch</th>
    		<th>Pool Percentage</th>
    		<th>Pool VM Count</th>
    		</tr>
   			 </thead>
     	<tbody>
       
        	<%for (PatchPool pool: pools){
        	     String percentDisplay;
        	     String typeDisplay="";
        	     String countDisplay="";
        	     double pct=pool.getPercent();
        	     int count=pool.getCount();
        	     
        	     if (pct==-1){
        	     	percentDisplay="";
        	     }
        	     else if( pct >thresholdDouble){
        	 	 	percentDisplay="<span class='label label-important'>"+pool.getPercent()+"</span>";
        	     }
        	     else{
        	     	percentDisplay=pool.getPercent()+"";
        	     }
        	     
        	     if (pool.getType().equals(PatchPool.Type.standalone.toString())){
        	     	typeDisplay="<span class='label label-important'>"+pool.getType()+"</span>";
        	     }else{
        	     	typeDisplay=pool.getType();
        	     }
        	       if (count>1 && pool.getType().equals(PatchPool.Type.dbcluster.toString())){
        	     	countDisplay="<span class='label label-important'>"+count+"</span>";
        	     }else{
        	     	countDisplay=count+"";
        	     }
        	     %>
        	     
        	   
        	     
        	     <tr><td><%=typeDisplay%></td><td><%=pool.getName()%></td><td><%=pool.getArch()==null?"":pool.getArch()%></td><td><%=percentDisplay%></td> <td><%=countDisplay%></td></tr>
        	<%}%>
        
        </tbody>
        </table>
        </td>       
        </tr>
         <tr>
         <td  colspan="8">
       	 <table class="table table-striped table-condensed">
    		<thead>
    		<tr>
    	    <th>Fqdn</th>
    		<th>IP</th>
    		<th>VPC</th>
    		<th>Num of VMs</th>
    		</tr>
   			 </thead>
     	<tbody>
        	<%for (PatchHypervisor hv: hvs){%>
        	     <tr><td><%=hv.getFqdn()%></td><td><%=hv.getIp()%></td><td><%=hv.getVpc()==null?"":hv.getVpc()%></td><td><%=hv.getVmCount()%></td> </tr>
        	<%}%>
        
        </tbody>
        </table>
        </td>       
        </tr>
    </tbody>
    </table>
    <% } %>
<UL class="inline">
<li>Total Batch:<%=batches.size()%></li>
<li>Total number of hypervisor:<%=totalHypervisors%><li>
</UL>
  
<% }else{ %>
	No batch details found.
<% }
%>
</div>
<%@include file="../../apifooter.jsp"%>
