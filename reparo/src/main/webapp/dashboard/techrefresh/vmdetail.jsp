<%@page import="org.apache.commons.lang.StringUtils" %>
<%@page import="com.ebay.cloud.reparo.api.data.Entity" %>
<%@page import="com.ebay.cloud.reparo.api.data.EntityResult" %>
<%@page import="com.ebay.cloud.reparo.api.data.EntityResponse" %>
<%@page import="com.ebay.cloud.reparo.stateserver.StateServer" %>
<%@page import="com.ebay.cloud.reparo.stateserver.StateConstants" %>
<%@page import="com.ebay.cloud.reparo.util.DateUtil" %>
<%@page import="com.ebay.cloud.reparo.util.ServletUtils" %>
<%@page import="com.ebay.cloud.reparo.techrefresh.TechrefreshStatus" %>
<%@page import="java.util.List" %>
<jsp:include page="../../header.jsp"/>
<jsp:include page="../navbar.jsp">
    <jsp:param name="header" value="techrefreshvms" />
</jsp:include>
<div class="resultdata">
<%
String formSubmitSucceed=(String)request.getAttribute("formSubmitSucceed");
EntityResponse it = (EntityResponse)pageContext.findAttribute("it");
EntityResult result = (it == null ? null : (it.getResult() == null || it.getResult().getResult() == null || it.getResult().getTotalNum() == 0) ? null : it.getResult());
if (result != null) {
    String nextStep="";
    List<Entity> r= result.getResult();
    Entity vm = r.get(0);
    Entity batch=null;
    String nextStepScheduled="";
    String trCompleteDate="";
    
    
    if (result.getTotalNum()>1){
    	batch=r.get(1);
    }
    
     if ("Techrefreshed".equalsIgnoreCase(vm.get("status"))){
     	trCompleteDate=vm.get("date_modified");
     }
    
    if (!"Techrefreshed".equalsIgnoreCase(vm.get("status")) && !"Pending".equalsIgnoreCase(vm.get("status"))){
    	if (batch==null){
    		nextStep="Migrate";
    		nextStepScheduled=vm.get("date_scheduled")==null?"":vm.get("date_scheduled");
    		
    	}else{
    		if (TechrefreshStatus.BatchStatus.ConfirmCutOver.toString().equals(batch.get("next_step"))){
    			nextStep="Shutdown";
    		}
    		if (TechrefreshStatus.BatchStatus.Completed.toString().equals(batch.get("next_step"))){
    			nextStep="Delete";
    		}
    		nextStepScheduled=batch.get("next_step_date_scheduled");
    	}
    }
%>
				
 <h3>Tech Refresh Compute Detail</h3>
 <%if ("true".equals(formSubmitSucceed)) {%>
   		<div class="alert alert-success">
  			Your update is submitted successfully.
   		</div>
<% } else if("false".equals(formSubmitSucceed)){ %>
		<div class="alert alert-error">
  			Your update failed.
   		</div>
<% }%>
    <table border=0 cellpadding="2" cellspacing="2">
    <tr><td nowrap><b>FQDN</b></td><td><%=vm.get("fqdn")%></td></tr><tr><td nowrap><b>IP</b></td><td><%=vm.get("ip")==null?"":vm.get("ip")%></td></tr>
    <tr><td nowrap><b>UUID</b></td><td><%=vm.get("uuid")==null?"":vm.get("uuid")%></td></tr><tr><td nowrap><b>VPC</b></td><td><%=vm.get("project_vpc")==null?"":vm.get("project_vpc")%></td></tr>
    <tr><td nowrap><b>Data Center</b></td><td><%=vm.get("dc")==null?"":vm.get("dc")%></td></tr><tr><td nowrap><b>AZ</b></td><td><%=vm.get("az")==null?"":vm.get("az")%></td></tr>
    <tr><td nowrap><b>Tenants</b></td><td><%=vm.get("tenants")==null?"":vm.get("tenants")%></td></tr><tr><td nowrap><b>Project Members</b></td><td style ="word-break:break-all"><%=vm.get("project_members")==null?"":vm.get("project_members")%></td></tr>
    <tr><td nowrap><b>Tech Refresh Path</b></td><td><%=vm.get("migration_path")%></td></tr><tr><td nowrap><b>Tech Rerefresh Status</b></td>
    <td>
       	 <% if ("Techrefreshed".equalsIgnoreCase(vm.get("status"))) { %>
                <span class="label label-success"><%=vm.get("status")%></span>
            <% } else if ("Failed".equalsIgnoreCase(vm.get("status"))) { %>
               <span class="label label-important"><%=vm.get("status")%></span>
            <% }else if ("Scheduled".equalsIgnoreCase(vm.get("status"))) { %>
               <span class="label label-warning"><%=vm.get("status")%></span>
            <% } 
            else { %>
                <span class="label label-info"><%=vm.get("status")%></span>
            <% } %>
    </td></tr>
    <tr><td nowrap><b>Tech Refresh State</b></td><td><%=vm.get("sub_status")==null?"":vm.get("sub_status")%></td></tr><tr><td nowrap><b>Tech Refresh Failed Reason</b></td><td><%=vm.get("note")==null?"":vm.get("note")%></td></tr>
    <tr><td nowrap><b>Tech Refresh Identified Date</b></td><td><%=vm.get("date_created")%></td></tr><tr><td nowrap><b>Tech Refresh Complete Date</b></td><td><%=trCompleteDate%></td></tr>
    <% if (batch !=null) { %>
    	 <tr><td nowrap><b>Batch Id</b></td><td><%=batch.get("batch_id")%></td></tr><tr><td nowrap><b>Other Computes in Batch</b></td>
    	 <td style ="word-break:break-all">
    	 	<% if (result.getTotalNum()>2){
    	 	    int i=2;
    	 	    Entity aEntity=null;
    	 	    while (i<result.getTotalNum()){
    	 	    	aEntity=r.get(i);
    	 	    	
    	 	%>
    	 	    	<a href="/reparo/techrefresh/vmdetail/<%=aEntity.get("fqdn")%>"><%=aEntity.get("fqdn")%></a>
    		<%  i++;
    		}}%>
    	 
    	 </td></tr>
    <%}%>
    
   <tr><td nowrap><b>Tech Refresh Next Step</b></td><td><%=nextStep%></td></tr><tr><td nowrap><b>Tech Refresh Next Step Scheduled</b></td><td>
   <%if ("".equals(nextStepScheduled)){%>
   	<%=nextStepScheduled%>
   <%}else{%>
   <form id="updateSchedule" action="/reparo/techrefresh/vmdetail/<%=vm.get("fqdn")%>" method="post">
   		<input name="nextStepScheduled" value="<%=nextStepScheduled%>">
   		<input class="btn btn-primary" type="submit" value="Update Scheduled Date">
   </form>
  <% }%>
   </td></tr>
    </table>
<% }else{ %>
	No Tech Refresh VM found.
<% }
%>
</div>
<%@include file="../../apifooter.jsp"%>
