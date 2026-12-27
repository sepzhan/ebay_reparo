<%@page import="com.ebay.cloud.reparo.api.data.Entity" %>
<%@page import="com.ebay.cloud.reparo.api.data.EntityResult" %>
<%@page import="com.ebay.cloud.reparo.api.data.EntityResponse" %>
<%@page import="com.ebay.cloud.reparo.techrefresh.TechrefreshStatus.SubStatus" %>
<%@page import="com.ebay.cloud.reparo.techrefresh.TechrefreshStatus" %>
<%@include file="../../header.jsp"%>
<% String uname = (String)request.getAttribute(LoginUtil.AUTH_COOKIE_NAME); 
  String nextStep =(String)request.getAttribute("nextStep");
  String nextStepScheduled =(String)request.getAttribute("nextStepScheduled");
%>
<div class="container-fluid">
   <h3>Generic Pool Tech Refresh Self Service Form</h3>
   <p> Following computes are hosted on assets which need be Tech Refreshed soon.  
   Please check action box for each compute and submit the form. We will take care flexup and flexdown computes based on your inputs.
   </p> 
   <p>Note: Based on HA rule, each pool needs to have at least 3 service instances in each region (PHX, SLC, LVS). 
   If pool computes count goes below 3 in one region, the flexdown will fail. You need to flexup new replacing compute before flexdown the old one. 
   Only PAAS managed pools support Flexup and pool decommission. For pools not managed by PAAS, please contact corresponding manage team for assistance. 
   </p>
    <% if (nextStepScheduled!=null && nextStepScheduled.length()>0){%>
   <p>
   <strong>All the nodes will be <%= nextStep%> by <%= nextStepScheduled%>.</strong>
   </p> 
   <%}%> 
   
<%
String batchId=(String)request.getAttribute("batchId");
String formSubmitSucceed=(String)request.getAttribute("formSubmitSucceed");
EntityResponse it = (EntityResponse)pageContext.findAttribute("it");
EntityResult result = (it == null ? null : (it.getResult() == null || it.getResult().getResult() == null || it.getResult().getTotalNum() == 0) ? null : it.getResult());
if (result == null) {
%>
   <p> No Techrefresh computes found.</p>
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

<form onsubmit="return confirm('Do you really want to submit the form?');" action="/reparo/techrefresh/genericpoolbatch" method="post">
    <input type="hidden" name="batchId" value="<%=batchId%>">
    <table id="myTable" class="table table-striped">
    <thead>
    <tr>
        <th>Pool</th>
        <th>Architecture</th>
        <th>Managed By</th>
        <th>Decommission Pools</th>
        <th>FQDN/IP</th>
        <th>Type</th>
        <th>Status</th>
        <th><label class="checkbox inline"><input id="ckReplaceAll" type="checkbox"> <strong>Replace </strong>(Flexup new one)</label></th>
        <th><label class="checkbox inline"><input id="ckFlexdownAll" type="checkbox"> <strong>Reclaim </strong>(Flexdown)</label></th>
    </tr>
    </thead>
     <tbody>
     <%
      String prePool=null;
      boolean poolChanged=false;
      for (Entity entity : result.getResult()) {
        String poolId=entity.get("function_id");
        String subStatus=entity.get("sub_status")==null?null:entity.get("sub_status").toString();
        String status=entity.get("status")==null?null:entity.get("status").toString();
        String note=entity.get("note")==null?null:entity.get("note").toString();
        String id=entity.get("id");
        String displayStatus="";
        String fqdn=entity.get("fqdn");
        String ip=(entity.get("ip")==null)?"":entity.get("ip");
        String displayFqdn=null;
        String managedBy=(entity.get("function_managedby")==null)?"":entity.get("function_managedby");
        String displayType=(entity.get("node_type")==null)?"":entity.get("node_type");
        String arch=(entity.get("function_arch")==null)?"":entity.get("function_arch");
       
        boolean showFlexdownOption=((subStatus==null) || (SubStatus.Replaced.toString().equals(subStatus)));
        boolean showReplaceOption=(subStatus==null && "paas".equalsIgnoreCase(managedBy));
        boolean showJira=("Failed".equals(status));
        
        //only the first one in the pool effects the checkbox show or hide
        boolean showDecomPoolOption=(subStatus ==null && "paas".equalsIgnoreCase(managedBy));
      
   
        
        if (prePool==null && poolId!=null){
        	prePool=poolId;
        	poolChanged=true;
        }
        else if (!prePool.equals(poolId)){
        	poolChanged=true;
        	prePool=poolId;
        }else{
        	poolChanged=false;
        }
       
       
        if ("Flexeddown".equals(subStatus)){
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
          <td><%if(poolChanged){%>
          <a href="/reparo/applicationServices/details/<%=poolId%>" title="click to find pool detail"><strong><%=poolId%></strong></a>
          <%}%>
          </td>
          <td><%if(poolChanged){%>
          <%=arch%>
          <%}%>
          </td>
          <td><%if(poolChanged){%>
          <%=managedBy%>
          <%}%>
          </td>
          <td>
           <%if(poolChanged && showDecomPoolOption){%><label class="checkbox"><input id="ckFlexdownPool" name=<%="ckFlexdownPoolName"+poolId%> type="checkbox" "><%}%>
          </td>
        <td>
            <a href="/reparo/serviceInstances/<%=poolId%>" title="click to find any new provisioned computes"><%=displayFqdn%>
         </td>
         <td>
            <%=displayType%>
         </td>
        <td>
       	 <%=displayStatus%>
        </td>
        <td><%if(showReplaceOption){%> <input name=<%="ckReplaceName"+id+":"+fqdn%> type="checkbox" class="ckReplace" id=<%="ckReplace"+id%>><%}%></td>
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
   <tr><td><span class="label label-info"><%=SubStatus.TobeFlexdown%></span></td><td> Compute is marked to be reclaimed and will be deleted soon.</td></tr>
   <tr><td><span class="label label-info"><%=SubStatus.Flexingdown%></span> </td><td> Compute is in the process of flexing down (deleting).</td></tr>
   <tr><td><span class="label label-success"><%=SubStatus.Flexeddown%></span></td><td> Compute is reclaimed (deleted). Tech Refresh for this compute is completed.</td></tr>
   <tr><td><span class="label label-info"><%=SubStatus.TobeReplaced%></span></td><td> Compute is marked as to be replaced. New compute will be created to replace the current one. </td></tr>
   <tr><td><span class="label label-info"><%=SubStatus.Replacing%></span></td><td> Compute is in the process of replacing.</td></tr>
   <tr><td><span class="label label-info"><%=SubStatus.Replaced%></span></td><td> New compute is flexed up to replace the current one, need cut over to the new compute and reclaim the old one. </td></tr>
    <tr><td><span class="label label-info"><%=SubStatus.TobePoolDecommission%></span></td><td> Pool is marked to be decommisioned and will be deleted soon.</td></tr>
   <tr><td><span class="label label-info"><%=SubStatus.PoolDecommissioning%></span></td><td> Pool is in the process of decommissioning.</td></tr>
   <tr><td><span class="label label-info"><%=SubStatus.PoolDecommissioned%></span></td><td> Pool is decommissioned. Tech Refresh for this compute is completed.</td></tr>
   <tr><td><span class="label label-important">Failed</span></td><td>Compute failed to be Tech Refreshed, please create a MOPS JIRA ticket for assistance. </td></tr>
   </table> 
  
 </form>
<% } %>
    <%@include file="/footer.jsp"%>
</div>
<script type="text/javascript">
$(function(){
	$("#ckReplaceAll").change(function(e){
		if (this.checked){
			$(".ckReplace").each(function(e){$(this).attr('checked', true)});
			$("#ckFlexdownAll").attr('checked', false);
			$(".ckFlexdown").each(function(e){$(this).attr('checked', false)});
			
		}else{
			$(".ckReplace").each(function(e){$(this).attr('checked', false)});
		}
	});
	$("#ckFlexdownAll").change(function(e){
		if (this.checked){
			$(".ckFlexdown").each(function(e){$(this).attr('checked',true)});
			$("#ckReplaceAll").attr('checked', false);
			$(".ckReplace").each(function(e){$(this).attr('checked',false)});
		}else{
			$(".ckFlexdown").each(function(e){$(this).attr('checked', false)});
		}
	});
	toggleCheckBox("ckFlexdown","ckReplace");
	toggleCheckBox("ckReplace","ckFlexdown");
	//toggle function
	function toggleCheckBox(ck1,ck2){
		$("."+ck1).change(function(e){
			if (this.checked){
				 var id=this.id.substring(ck1.length);
	    	 	 var ck2Id=ck2+id;
	    	 	 var ck2Checkbox=$("#"+ck2Id);
	    	 	 if(ck2Checkbox){
	    	   		ck2Checkbox.attr('checked', false)
	    	 	}
			}
		});
	}
	$("#ckFlexdownPool").click(function(){
    	var checked = $(this).is(':checked');
    	if(checked) {
        	if(!confirm('Decommissioning a pool will remove its ApplicationService, Cluster and AccessPoints (AppTier, WebTier, DNS) and CNames. Are you sure you want to proceed?')){         
            	$(this).removeAttr('checked');
        	}
    	}
	});
});

</script> 
</body>
</html>
