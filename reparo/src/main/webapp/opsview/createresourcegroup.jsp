<%@page import="java.util.*"%>
<%@page import="org.apache.commons.lang.StringUtils" %>
<%@page import="com.ebay.cloud.reparo.config.PaasContext" %>
<%@page import="com.ebay.cloud.reparo.api.data.Entity" %>
<%@page import="com.ebay.cloud.reparo.api.data.EntityResult" %>
<%@page import="com.ebay.cloud.reparo.api.data.EntityResponse" %>
<%@page import="com.ebay.cloud.reparo.opsview.OpsviewUtil" %>
<%@include file="../header.jsp"%>
<jsp:include page="navbar.jsp">
    <jsp:param name="header" value="createresourcegroup" />
</jsp:include>
<div class="resultdata">
<%
EntityResponse it = (EntityResponse)pageContext.findAttribute("it");
EntityResult result = (it == null ? null : (it.getResult() == null ? null : it.getResult()));
if (result == null) {
%>
    <b>The operations console is not available.</b>
<% } else { %>

    <h4>Create Resource Group</h4>      
        An resource group is a collection of bare metal or VMs that defines a
        functional component.  Typical resource groups might include DNS servers
        or load balancers.
        <br/><br/>
        <table class="table table-condensed" style = "width:40%" id="resourceTable"><tbody>
        <tr valign=top><td><b>Name*</b></td>
            <td><input id="resourcegroupname" type="text" class="input-xlarge" name="resourcegroupname" placeholder="Descriptive name, i.e. Production DNS" value=""></td></tr>
        <tr valign=top><td><b>Manager DL*</b></td>
            <td><input id="managerdl" type="text" class="input-xlarge" name="managerdl" placeholder="DL of group, i.e. DL-eay-GCS-eng-clm" value=""></td></tr>
        <tr valign=top><td><b>Resource*</b></td>
            <td><input id="resource" type="text" class="input-xlarge searchResource" name="resource" placeholder="Baremetal or VM IP / Hostname" value=""><div class="suggestions"> </div></td><td><a href="#" class="insert-more"><i class="icon-plus"></i></a></td></tr>
        </tbody></table>
        <a class="btn btn-info btn-large" href="#" onClick="createResourceGroup()">Create Resource Group</a>
<% } %>
</div>
<script type="text/javascript">

	var divCount = 1;
	function _getUniqueTrendingDivId() {
		return  'Search'
				+ (this.divCount++);
	}
		
	$(".insert-more").live('click', function() {	 
		 $("#resourceTable").each(function () {
	         var tds = '<tr ><td style="border:0px;"></td>';
			 var divid = _getUniqueTrendingDivId();
	         tds += '<td><input id="'+divid+'" type="text" class="input-xlarge searchResource'+divid+'" name="resource" placeholder="Baremetal or VM IP / Hostname" value=""><div class="suggestions'+divid+'"> </div></td><td style="border:0px;"><a href="#" class="insert-less"><i class="icon-minus"></i></a>&nbsp;&nbsp;<a href="#" class="insert-more"><i class="icon-plus"></i></a></td>';
	         
	         if ($('#resourceTable tr:last')) {
	        	 $(this).find('th:last, td:last').remove();
	         }
	                 
	         tds += '</tr>';
	         if ($('tbody', this).length > 0) {
	             $('tbody', this).append(tds);
	         } else {
	             $(this).append(tds);
	         }
	     });  
	});
	
	$(".insert-less").live('click', function() {
		if ($('#resourceTable tr').length > 4) {
			$("#resourceTable").each(function () {
				if ($('#resourceTable tr:last').prev()) {
					var tds = '<td style="border:0px;"><a href="#" class="insert-less"><i class="icon-minus"></i></a>&nbsp;&nbsp;<a href="#" class="insert-more"><i class="icon-plus"></i></a></td>';
					$('#resourceTable tr:last').prev().append(tds);
				};
			});
		}
		
		if ($('#resourceTable tr').length > 3) {
			$(this).parent().parent().remove();
		}	
		
		if ($('#resourceTable tr').length == 3) {
			$("#resourceTable").each(function () {
				jQuery.each($('tr:last', this), function () {
		             var tds = '<td style="border:0px;"><a href="#" class="insert-more"><i class="icon-plus"></i></td>';
		             $(this).append(tds);
		        });
			});
		}
	});
	
	function updateCB(ss, method) {
        if (ss.JSON.status !== undefined && ss.JSON.status.status == "OK") {
            handleSuccess(ss.JSON.status.message);
        }
    }
	
	function createResourceGroup() {
		if ($('#resourcegroupname').val() == '' || $('#managerdl').val() == '' || $('#resource').val() == '') {
			alert('Please enter all mandatory fields.');
			return false;
		}
		var empName = $("input[name=resource]").map(function(){
			   return $(this).val();
		}).get().join(",");

        SS.call("resourcegroup/create",
        {   
    		'resourcegroupname': $('#resourcegroupname').val(),
    		'managerdl' : $('#managerdl').val(),
    		'resource' : empName
        },
          updateCB);
    }
</script>

<script id="searchServerTemplate" type="text/x-handlebars-template">
    <table class="tablesorter table table-bordered table-striped table-condensed"><thead>
    <tr><th>Server</th><th>Type</th><th>COS</th></tr></thead><tbody>
    {{#results}}
            <tr valign=top>
            <td nowrap><a href="#" onclick="populateResourceName('{{_name}}', '{{../ss.JSON.filter}}')">{{_name}}</a></td>
            <td nowrap><span class="label label-inverse">Server</span></td>
            <td>{{classOfService}}</td>
            
        </tr>
    {{/results}}
    </tbody></table>
  </script>
<%@include file="../apifooter.jsp"%>
