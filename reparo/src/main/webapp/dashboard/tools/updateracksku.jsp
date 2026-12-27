<%@page import="org.apache.commons.lang.StringUtils" %>
<%@page import="com.ebay.cloud.reparo.util.ServletUtils" %>
<%@page import="com.ebay.cloud.reparo.stateserver.StateServer" %>
<%@page import="java.util.Collections" %>
<%@include file="../../header.jsp"%>
<jsp:include page="../navbar.jsp">
    <jsp:param name="header" value="tools" />
</jsp:include>
<div class="resultdata">
    <div class="span11" style="margin:4px">
        <div class="box-header" style="background:#EFEFEF">
            <i class="icon-wrench"></i> Update SKU for all assets in a rack
        </div>
        <%
		EntityResponse it = (EntityResponse)pageContext.findAttribute("it");
		EntityResult result = (it == null ? null : (it.getResult() == null || it.getResult().getResult() == null || it.getResult().getTotalNum() == 0) ? null : it.getResult());
		%>
        <div class="box-table"><div class="content-inner">
        Please provide Rack IDs or Asset IDs as input. This tool updates the SKU for all assets in the given input.
        <br/><br/>
        <form method="POST" action="/reparo/tools/updateracksku"
        onsubmit="return validateForm()">
        <table border=0 cellpadding=2 cellspacing=2>
        <tr valign=top><td><b>Racks or Assets </b></td><td>
            <textarea name="ids" class="span10" rows="15" placeholder="LVS:LVS02:01-710:08:02, SLC:SLC03:01-710:08:03 &#10;&#10; OR &#10;&#10; ASSET00999999, ASSET00999998" required style="width: 500px;"></textarea>
            </td></tr>
        <tr valign=top><td><b>SKU</b></td><td>
            <select id="sku" name="sku">
            <option value="-1">----select sku----</option>
            <% EntityResult skuconfigList = StateServer.getInstance().SKUConfigurations(StateServer.SOURCE.DEFAULT);
            		Collections.sort(skuconfigList.getResult());
            		for (Entity skuconfig: skuconfigList.getResult()) { %>
            			<option value="<%=skuconfig.getName()%>"><%=skuconfig.getName()%></option>
        			<% } %>
        		</select>
        	</td></tr>
        <tr valign=top><td><b>Memory (GiB)</b></td><td>
           <input id="memory" type="text" name="memory" class="input-xlarge" placeholder="128 GiB">
        </td></tr>
        </table>
        
        <input class="btn btn-primary" style="position:relative;top:10px;width:180px" type="submit" value="Submit">
        </form>
        </div>
        </div>

		<%
		if (result != null) {
			int status = it.getStatus().getStatusCode();
			String msg = it.getStatus().getMessage();
		%>
		<br>
		<h4><%=msg%></h4>
		<br>

		<% } %>

	</div>
</div>

<script type="text/javascript">
	function validateForm() {
		if($('#ids').val() == '') {
			alert('Please enter one or more racks');
			return false;
		}		
		return true;
	}
	
</script>
<%@include file="../../apifooter.jsp"%>
