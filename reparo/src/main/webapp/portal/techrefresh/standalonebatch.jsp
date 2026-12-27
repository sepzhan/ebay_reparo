<%@page import="com.ebay.cloud.reparo.api.data.Entity" %>
<%@page import="com.ebay.cloud.reparo.api.data.EntityResult" %>
<%@page import="com.ebay.cloud.reparo.api.data.EntityResponse" %>
<%@page import="com.ebay.cloud.reparo.techrefresh.TechrefreshStatus.SubStatus" %>
<%@page import="com.ebay.cloud.reparo.techrefresh.TechrefreshStatus" %>

<%@include file="../../header.jsp"%>
<% String uname = (String)request.getAttribute(LoginUtil.AUTH_COOKIE_NAME);
   String nextStep =(String)request.getAttribute("nextStep");
   String nextStepScheduled =(String)request.getAttribute("nextStepScheduled");
   String nextNextStepScheduled =(String)request.getAttribute("nextNextStepScheduled");
 %>
<div class="container-fluid">
   <h3>Stand Alone Computes Tech Refresh Self Service Form</h3>
   <p> Following stand alone computes are hosted on assets which need be Tech Refreshed.
   Stand alone computes are production computes which do not have associated application services.  
   Stand alone computes can not be flex up and flex down and create management overhead for owners and Managed OPS team. 
   </p>
   <p>
   To replace these Stand alone computes, please create new application services and provision new replacement computes in a application service.
   If your application architecture is Raptor, please go to <a href="https://app.altus.vip.ebay.com/">Altus</a> to create Raptor application.
   If your application architecture is Generic, please go to <a href="http://superform.vip.ebay.com/generic_pool/">Super Form</a> to create Generic application. 
   </p> 
   <% if (TechrefreshStatus.BatchStatus.ConfirmCutOver.toString().equals(nextStep) && nextStepScheduled !=null && nextStepScheduled.length()>0){%>
   <p>
   Please confirm decommission on each compute and submit the form. 
   <strong>Even if we do not receive your confirmation, your computes will be shutdown by <%= nextStepScheduled%> and deleted by <%= nextNextStepScheduled%>.</strong>
   </p> 
   <%}%>
    <% if (TechrefreshStatus.BatchStatus.Completed.toString().equals(nextStep) && nextStepScheduled !=null && nextStepScheduled.length()>0){%>
   <p>
   <strong>Your computes will be deleted by <%= nextStepScheduled%>.</strong>
   </p> 
   <%}%>
   
<%
String batchId=(String)request.getAttribute("batchId");
String formSubmitSucceed=(String)request.getAttribute("formSubmitSucceed");
EntityResponse it = (EntityResponse)pageContext.findAttribute("it");
EntityResult result = (it == null ? null : (it.getResult() == null || it.getResult().getResult() == null || it.getResult().getTotalNum() == 0) ? null : it.getResult());
if (result == null) {
%>
   <p> No Tech Refresh computes found.</p>
<% } else {
if ("true".equals(formSubmitSucceed)) {%>
   		<div class="alert alert-success">
  			Your form is submitted successfully. You will be notified on the Tech Refresh progress.
   		</div>
<% } else if("false".equals(formSubmitSucceed)){ %>
		<div class="alert alert-error">
  			Your form submission failed. Please try again later.
   		</div>
		<% }%>

<form onsubmit="return confirm('Do you really want to submit the form?');" action="/reparo/techrefresh/standalonebatch" method="post">
    <input type="hidden" name="batchId" value="<%=batchId%>">
    <table id="myTable" class="table table-striped">
    <thead>
    <tr>
        <th>FQDN/IP</th>
         <th>Type</th>
        <th>Status</th>
        <th><label class="checkbox inline"><input id="ckFlexdownAll" type="checkbox"> <strong>Decommission </strong>(not needed anymore)</label></th>
    </tr>
    </thead>
     <tbody>
     <%
      for (Entity entity : result.getResult()) {
        String assetId=entity.get("src_asset_id");
        String rackId=entity.get("src_rack_id");
        String subStatus=entity.get("sub_status")==null?null:entity.get("sub_status").toString();
        String status=entity.get("status")==null?null:entity.get("status").toString();
        String note=entity.get("note")==null?null:entity.get("note").toString();
        String id=entity.get("id");
        String displayStatus="";
        String fqdn=entity.get("fqdn");
        String ip=(entity.get("ip")==null)?"":entity.get("ip");
        String displayFqdn=null;
        boolean showFlexdownOption=(subStatus==null);
        String nodeType=(entity.get("node_type")==null)?"":entity.get("node_type");
       
        if (SubStatus.Deleted.toString().equals(subStatus)){
        	displayFqdn="<strike>"+fqdn+" / "+ip+"</strike>";
        }else{
        	displayFqdn=fqdn+" / "+ip;
        }
        if ("Failed".equals(status)){
        	if (note==null){
        		displayStatus="<span class=\"label label-important\">"+status+"</span>";
        	}else{
        	  displayStatus="<span class=\"label label-important\">"+note+"</span>";
        	}
        }else if("Techrefreshed".equals(status)){
        	displayStatus="<span class=\"label label-success\">"+subStatus+"</span>";
        }
        else{
        	displayStatus=(subStatus==null)?"":("<span class=\"label label-info\">"+subStatus+"</span>");
        }
         %>
      
        <tr>
        <td>
            <a href="/reparo/servers/<%=ip%>?assetid=<%=assetId%>&rackid=<%=rackId%>" title="click to view compute detail"><%=displayFqdn%>
        </td>
         <td>
       	 <%=nodeType%>
        </td>
        <td>
       	 <%=displayStatus%>
        </td>
        <td><%if(showFlexdownOption){%> <input name=<%="ckFlexdownName"+id+":"+fqdn%> type="checkbox" class="ckFlexdown" id=<%="ckFlexdown"+id%>><%}%></td>
        </tr>
    <% } %>
   
     </tbody>
    </table>
    <div>
    <button type="submit" class="btn btn-primary pull-right">Submit</button>&nbsp;
    <button type="reset" class="btn pull-right">Reset</button>
    <div>
   <legend>
   Status: 
   </legend>
   <table id="legendT" border="0">
   <tr><td><span class="label label-info"><%=SubStatus.Shutdown%></span> </td><td> Compute is shutdown, but can be started again.</td></tr>
   <tr><td><span class="label label-info"><%=SubStatus.TobeDecommissioned%></span></td><td> Compute is marked as to be decommissioned. Compute will be shutdown first, then deleted. </td></tr>
   <tr><td><span class="label label-info"><%=SubStatus.Deleted%></span></td><td> Compute is deleted permanently and can not be recover anymore.</td></tr>
   <tr><td><span class="label label-info"><%=SubStatus.Deleting%></span></td><td> Compute is in the process of deleting.</td></tr>
   <tr><td><span class="label label-info"><%=SubStatus.Shutingdown%></span></td><td> Compute is in the process of shuting down.</td></tr>
   <tr><td><span class="label label-info"><%=SubStatus.TobeDeleted%></span></td><td> Compute is marked as to be deleted and will be deleted soon.</td></tr>
   <tr><td><span class="label label-important">Failed</span></td><td> Compute failed to be Tech Refreshed, please create a MOPS JIRA ticket for assistance. </td></tr>
   </table> 
  
 </form>
<% } %>
    <%@include file="/footer.jsp"%>
</div>
<script type="text/javascript">
$(function(){
	$("#ckFlexdownAll").change(function(e){
		if (this.checked){
			$(".ckFlexdown").each(function(e){$(this).attr('checked',true)});
		}else{
			$(".ckFlexdown").each(function(e){$(this).attr('checked', false)});
		}
	});
});

</script> 
</body>
</html>
