<%@page import="com.ebay.cloud.reparo.api.data.Entity" %>
<%@page import="com.ebay.cloud.reparo.api.data.EntityResult" %>
<%@page import="com.ebay.cloud.reparo.api.data.EntityResponse" %>
<%@include file="../../header.jsp"%>
<% String uname = (String)request.getAttribute(LoginUtil.AUTH_COOKIE_NAME); 
   String formSubmitSucceed = (String)request.getParameter("succeed");
   String formAction = (String)request.getParameter("action");
   EntityResponse it = (EntityResponse)pageContext.findAttribute("it");
   EntityResult result = (it == null ? null : (it.getResult() == null || it.getResult().getResult() == null || it.getResult().getTotalNum() == 0) ? null : it.getResult());
   int allVMCount=result ==null?0:result.getTotalNum();
   int expiredVMCount=0;
%>
<div class="container-fluid">
   <div>
   <span id="pageTitle" class="lead"></span>
   <div class="label label-important">This page have been moved</div>
   </div>
  
   <p> <br>
   Dear C3 customer,  
   The dashboard you are trying to access has been relocated to <a href="https://c3.corp.ebay.com/leases">https://c3.corp.ebay.com/leases</a>
   
   </p>
   <p>
   <div class="label label-important">Important Tech-Refresh Information</div>
   <div><br>Some of your VMs at <a href="https://c3.corp.ebay.com/leases">https://c3.corp.ebay.com/leases </a> might be hosted on Hypervisors scheduled for Tech-Refresh. Even though, you will be able to extend their expiration dates they will be deleted on the scheduled for Tech-Refresh date.
   In case you have such VMs, you will receive another email when the Tech-Refresh date comes closer.
   </div>
   </p> 
<%--    <%

if (result == null) {
%>
   <p> No vms found.</p>
<% } else {
if ("true".equals(formSubmitSucceed)) {%>
   		<div class="alert alert-success">
   		    <%if ("doExtend".equals(formAction)) {%>
  				Your vms expiration date is extended successfully. 
  			<%}else{%>
  				You request is submitted successfully, it will take several minutes to complete this request.
  			<%}%>
   		</div>
<% } else if("false".equals(formSubmitSucceed)){ %>
		<div class="alert alert-error">
  			Your request submission failed. Please try again later.
   		</div>
		<% }%>

<form id="vmform" action="/reparo/cloudminion/myvms" method="post">
     <input type="hidden" id="hiddenFormAction" name="formAction" value="">
     <p>
    	<button type="button" onclick="submitForm('delete')" class="btn btn-primary">Delete</button>
    	<button type="button" onclick="submitForm('resume')" class="btn btn-primary">Resume</button>
    	<button type="button" onclick="submitForm('extend')" class="btn btn-primary">Extend Expiration Date</button>
   	    <button type="reset" class="btn">Reset</button>
    </p>
    <div><strong>Total: <span id="vmTotalSpan"><span></strong>
    <div>
    
    <table id="myTable" class="tablesorter table table-bordered table-striped table-condensed">
    <thead>
    <tr>
        <th><label class="checkbox inline"><input id="ckAll" type="checkbox"></label></th>
        <th>Instance Name</th>
        <th>IP</th>
        <th>Project</th>
        <th>VPC</th>
        <th>AZ</th>
        <th>State</th>
        <th>Expiration Date</th>
        <th>Techrefresh Scheduled</th>
    </tr>
    </thead>
     <tbody id="vmsTBody">   
     </tbody>
    </table>
    <p>
    	<button type="button" onclick="submitForm('delete')" class="btn btn-primary">Delete</button>
    	<button type="button" onclick="submitForm('resume')" class="btn btn-primary">Resume</button>
    	<button type="button" onclick="submitForm('extend')" class="btn btn-primary">Extend Expiration Date</button>
   	    <button type="reset" class="btn">Reset</button>
    </p>
    <script id="allVMTemplate" type="text/template">
    <%  
      for (Entity entity : result.getResult()) {
        String hostName=entity.get("hostname");
        String uuid = entity.get("uuid");
        String ip=entity.get("ip");
        String state=entity.get("vm_state");
        String project=entity.get("project");
        String vpc=entity.get("vpc");
        String az=entity.get("az");
        String tyear=entity.get("techrefresh_year");
        String tmonth=entity.get("techrefresh_month_int");
        String tscheduled="NA";
        String expired=(entity.get("expiration_date")==null || "null".equalsIgnoreCase(entity.get("expiration_date")))?"NA":"<span class=\"label label-important\">"+entity.get("expiration_date");
        if (tyear !=null && !"0".equals(tyear) && tmonth !=null && !"0".equals(tmonth)){
        	tscheduled="<span class=\"label label-important\">"+tyear+"-";
        	if (tmonth.length()<2){
        		tmonth="0"+tmonth;
        	}
        	tscheduled+=tmonth;
        }
     %>
     <tr>
          <td><input name=<%="ck"+uuid%> type="checkbox" class="ck" value=<%=uuid+":"+hostName+":"+az%>></td>
          <td><%=(hostName==null)?"":hostName%>
          </td>
          <td><%=(ip==null)?"":ip%>
          </td>
          <td><%=(project==null)?"":project%>
          </td>
          <td>
           <%=(vpc==null)?"":vpc%>
          </td>
          <td>
            <%=(az==null)?"":az%>
           </td>
         <td class="vmstate">
            <%=(state==null)?"":state%>
         </td>
        <td>
       	 <%=expired%>
        </td>
         <td>
       	 <%=tscheduled%>
        </td>
        </tr>
    <% } %>
    </script>
    <script id="expiredVMCountTemplate" type="text/template">
     	<%=expiredVMCount%>
    </script>
     <script id="expiredVMTemplate" type="text/template">
    <%  
      for (Entity entity : result.getResult()) {
        String hostName=entity.get("hostname");
        String uuid = entity.get("uuid");
        String ip=entity.get("ip");
        String state=entity.get("vm_state");
        String project=entity.get("project");
        String vpc=entity.get("vpc");
        String az=entity.get("az");
        String expired=entity.get("expiration_date");
        String tyear=entity.get("techrefresh_year");
        String tmonth=entity.get("techrefresh_month_int");
        String tscheduled="NA";
        
        if (expired==null || "null".equalsIgnoreCase(expired)){
        	continue;
        }
        expired="<span class=\"label label-important\">"+expired;
       if (tyear !=null && !"0".equals(tyear) && tmonth !=null && !"0".equals(tmonth)){
        	tscheduled="<span class=\"label label-important\">"+tyear+"-";
        	if (tmonth.length()<2){
        		tmonth="0"+tmonth;
        	}
        	tscheduled+=tmonth;
        }
        expiredVMCount++;
     %>
     <tr>
          <td><input name=<%="ck"+uuid%> type="checkbox" class="ck" value=<%=uuid+":"+hostName+":"+az%>></td>
          <td><%=(hostName==null)?"":hostName%>
          </td>
          <td><%=(ip==null)?"":ip%>
          </td>
          <td><%=(project==null)?"":project%>
          </td>
          <td>
           <%=(vpc==null)?"":vpc%>
          </td>
          <td>
            <%=(az==null)?"":az%>
           </td>
         <td class="vmstate">
            <%=(state==null)?"":state%>
         </td>
        <td>
       	 <%=expired%>
        </td>
         <td>
       	 <%=tscheduled%>
        </td>
       
        </tr>
    <% } %>
    </script>
      <script id="expiredVMCountTemplate" type="text/template">
     	<%=expiredVMCount%>
     </script>
       <script id="allVMCountTemplate" type="text/template">
     	<%=allVMCount%>
     </script>
     <script id="expiredVMPageTitleTemplate" type="text/template">
     	<strong><%=uname.toUpperCase()%>'s C3 Unused VMs</strong>
     </script>
       <script id="allVMPageTitleTemplate" type="text/template">
     	<strong><%=uname.toUpperCase()%>'s C3 VMs</strong>
     </script>
     <div class="modal fade hide" id="extendModal">
        <div class="modal-header">
        <a class="close" data-dismiss="modal">&times;</a>
        <h4>Extend my vms life from current expiration date to another: </h4>
        </div>
        <div class="modal-body">
            <ul class="unstyled">
            <li><label class="radio"><input type="radio" name="extensionRadios" id="optionsRadios1" value="1" checked>
  			one month
			</label>
			</li>
			<li>
			<label class="radio"><input type="radio" name="extensionRadios" id="optionsRadios2" value="3">
  			three month
			</label>
			</li>
			<li>
			<label class="radio"><input type="radio" name="extensionRadios" id="optionsRadios3" value="6">
  			six month
			</label>
			</li>
			</ul>
			
			If you require an expiration date longer than 6 months, please&nbsp;
			<a href="https://jirap.corp.ebay.com/browse/CCC/" target="_blank">
			<input type="button" class="btn btn-mini btn-inverse" value="Open Jira"></a>
			&nbsp;with justification for keeping the VM longer.
        </div>
        <div class="modal-footer">
        <a href="#" class="btn" data-dismiss="modal">Cancel</a>
        <a href="#" class="btn btn-primary" onClick="submitForm('doExtend')">Submit</a>
        </div>
 </div>
 </form>
<% } %> --%>
    <%@include file="/apifooter.jsp"%>
</div>
<!-- <script type="text/javascript">
$(function(){ 
    showVMContent('allVMPageTitleTemplate','allVMTemplate','allVMCountTemplate');
    
    $("#myTable").tablesorter(
	 {headers: { 
            0: { 
                // disable it by setting the property sorter to false 
                sorter: false 
            },
            7: 
            { sorter: "expiration_date_column"},
            8: 
            { sorter: "expiration_date_column"}
        }, 
	 sortList:[[7,0]]
	 }
	 );
  
    //custom sorter
    $.tablesorter.addParser({ 
    id: 'expiration_date_column', 
    is: function(s) { 
        // return false so this parser is not auto detected 
        return false; 
    }, 
    format: function(s) { 
        if (s ==null || s.length<10){
        	return "2099-01-01";
        }else{
        	return s;
        }
    }, 
    // set type, either numeric or text 
    type: 'text' 
    }); 

	$("#ckAll").change(function(e){
		if (this.checked){
			$(".ck").each(function(e){$(this).attr('checked', true)});
		}else{
			$(".ck").each(function(e){$(this).attr('checked', false)});
		}
	});
	$("#showAllBtn").click(function(){
		$("#showAllBtn").addClass("hide");
		$("#showExpiredBtn").removeClass("hide");
		showVMContent('allVMPageTitleTemplate','allVMTemplate','allVMCountTemplate');
		
	});
	$("#showExpiredBtn").click(function(){
	    $("#showExpiredBtn").addClass("hide");
		$("#showAllBtn").removeClass("hide");
		showVMContent('expiredVMPageTitleTemplate','expiredVMTemplate','expiredVMCountTemplate');
		
	});
});

function showVMContent(pageTitleTemplate,vmTemplate,countTemplate){
	//default be expired vms only
	var pageTitle = document.getElementById(pageTitleTemplate).innerHTML;
	 document.getElementById('pageTitle').innerHTML = pageTitle;
	var vmTemplate = document.getElementById(vmTemplate).innerHTML;
    document.getElementById('vmsTBody').innerHTML = vmTemplate;
    var vmCountTemplate = document.getElementById(countTemplate).innerHTML;
    document.getElementById('vmTotalSpan').innerHTML = vmCountTemplate;
    //sort table after the template replace
    $("#myTable").trigger('update'); //need this line to clear table sorter cache
}

function submitForm(action){
    //check has selected items
    var itemCount=0;
    $(".ck").each(function(e){
    	if (this.checked){
    		itemCount++;
    	}
    	}
    );
    if (itemCount==0){
    	return alert("Please select one or more vms to take actions!");
    }
    $('#hiddenFormAction').val(action);
    if (action=='delete' && confirm('Do you really want to delete vms ?')){
    	$('#vmform').submit();
    }
    else if (action=='resume'){
        var vmState;
        var canResume=true;
        //validation, only can resume suspended and stopped ones
          $(".ck").each(function(e){
    		if (this.checked){
    			vmState=$(this).closest("tr").find("td.vmstate").text().trim();
    			if (vmState != "stopped" && vmState!="suspended"){
    				canResume=false;
    				return canResume;
    			}
    		}
    		}
        );
        if (!canResume){
        	return alert("You can only resume stopped or suspended vms !");
        }
        else if(confirm('Do you really want to resume vms ?')){
    		$('#vmform').submit();
    	}
    } 
    else if (action=='extend'){
    	$('#extendModal').modal({show:true});
    }
    else if (action=='doExtend' && confirm('Do you really want to extend vms ?')){
    	$('#vmform').submit();
    } 
}

</script>  -->
</body>
</html>