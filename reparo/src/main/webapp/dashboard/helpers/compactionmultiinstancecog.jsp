<%@page import="org.apache.commons.lang.StringUtils" %>
<%@page import="com.ebay.cloud.reparo.api.data.Entity" %>
<%@page import="com.ebay.cloud.reparo.auth.LoginUtil" %>
<%@page import="com.ebay.cloud.reparo.config.PaasContext" %>
<%@page import="com.ebay.cloud.reparo.stateserver.StateConstants" %>
<%@page import="com.ebay.cloud.reparo.stateserver.StateServerUtil" %>
<%@page import="com.ebay.cloud.reparo.api.data.EntityResponse" %>

<%EntityResponse it1 = (EntityResponse)pageContext.findAttribute("it");%>
<ul class="nav nav-list">
    <li class="dropdown">
    <a class="btn dropdown-toggle" data-toggle="dropdown" href="">
    <i class="icon-cog"></i> <b class="caret"></b></a>
    <ul class="dropdown-menu pull-right">
        <li><a onclick="compactinstances('<%=it1.getId()%>')">Compact Instances</a></li>
   </ul></li>
</ul>

<script>
	function compactinstances(appserviceid) {
		if (confirm("Are you sure you want to compact all the selected vm's?")) {
			var checkedVals = $('input[name=targets]:checked').map(function() {
			    return this.value;
			}).get();
			if (checkedVals == "") {
				alert('Please select atleast one instance to compact');
				return false;
			}
			var url = "/reparo/serviceInstances/windowscompaction/"+appserviceid +"/"+ checkedVals.join(",");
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
