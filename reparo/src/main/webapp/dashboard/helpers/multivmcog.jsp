<%@page import="org.apache.commons.lang.StringUtils" %>
<%@page import="com.ebay.cloud.reparo.api.data.Entity" %>
<%@page import="com.ebay.cloud.reparo.auth.LoginUtil" %>
<%@page import="com.ebay.cloud.reparo.config.PaasContext" %>
<%@page import="com.ebay.cloud.reparo.stateserver.StateConstants" %>
<%@page import="com.ebay.cloud.reparo.stateserver.StateServerUtil" %>

<%Entity vmasset = (Entity)pageContext.getAttribute("asset"); %>
<ul class="nav nav-list">
    <li class="dropdown">
    <a class="btn dropdown-toggle" data-toggle="dropdown" href="">
    <i class="icon-cog"></i> <b class="caret"></b></a>
    <ul class="dropdown-menu pull-right">
        <li><a onclick="restartvms()">Reboot VM's(soft)</a></li>
        <li><a onclick="movetosacheck('<%=vmasset.getName()%>', '<%=vmasset.get("rackid")%>')">Move to SACHECK</a></li>
    </ul></li>
</ul>

<script>
	function restartvms() {
		if (confirm("Are you sure you want to restart all the selected vm's?")) {
			var checkedVals = $('input[name=targets]:checked').map(function() {
			    return this.value;
			}).get();
			if (checkedVals == "") {
				alert('Please select atleast one vm to reboot');
				return false;
			}
			var url = "/reparo/serviceInstances/reboot/"+ checkedVals.join(",") + "?type=vm";
			window.location.href = url;
		}
	}
	
	function movetosacheck(vmassetid, vmrackid) {
		if (confirm("Are you sure you want to move to SACHECK all the selected vm's?")) {
			var checkedVals = $("input[name=targets]:checked").map(function () {
				return this.value;
			}).get().join(",");
			if (checkedVals == "") {
				alert("Please select atleast one vm to move to SACHECK");
				return false;
			}
			$('body').addClass('loading');
			var url = "/reparo/serviceInstances/bulkadminstatus/"+ checkedVals + "?type=vm&vmrackid="+vmrackid+"&vmassetid="+vmassetid+"&action=SACHECK";
			window.location.href = url;
		}
	}
	
	$('#select-all').click(function(event) { 
        if (this.checked) {
           // Iterate each checkbox
           $("#dTable tr:visible").find("input[name='targets']:not(:disabled)").each(function(){
               this.checked = true;  
           });
        } else {
	       	$("#dTable tr:visible").find("input[name='targets']:not(:disabled)").each(function(){
	               this.checked = false;
	        });
        }
    });
</script>
