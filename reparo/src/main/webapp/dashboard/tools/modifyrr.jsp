<%@page import="org.apache.commons.lang.StringUtils" %>
<%@page import="com.ebay.cloud.reparo.util.ServletUtils" %>
<%@page import="com.ebay.cloud.reparo.stateserver.StateServerUtil" %>
<%@page import="com.ebay.cloud.reparo.stateserver.StateServer" %>
<%@page import="com.ebay.cloud.reparo.stateserver.StateConstants" %>
<%@include file="../../header.jsp"%>
<jsp:include page="../navbar.jsp">
    <jsp:param name="header" value="tools" />
</jsp:include>
<div class="resultdata">
    <div class="span11" style="margin:4px">
        <div class="box-header" style="background:#EFEFEF">
            <i class="icon-wrench"></i> Change Reserved Resource For Multiple Assets
        </div>
        <div class="box-table"><div class="content-inner">
        Please provide the list of AssetIDs and choose the new RR value.
        <br/><br/>
				<form method="POST" action="/reparo/assets/bulkreservedresource" onsubmit="return validateForm()">
					<table border=0 cellpadding=2 cellspacing=2>
						<tr valign=top>
							<td><b>Assets </b></td>
							<td><textarea name="AssetIDs" id="AssetIDs" class="span10" rows="15" placeholder="ASSET00999999,ASSET00999998" required style="width: 500px;"></textarea></td>
						</tr>
						<tr valign=top><td><b>Reserved Resource</b></td><td>
				            <select id="reservedresource" name="reservedresource">
				            <% 
        							EntityResult rrs = StateServer.getInstance().getAllReservedResources(StateServer.SOURCE.DEFAULT);
				            		for (Entity rr: rrs.getResult()) { %>
				            			<option value="<%=rr.getName()%>"><%=rr.getName()%></option>
				        			<% } %>
				        		</select>
				        	</td></tr>
					</table>

					<input class="btn btn-primary" style="position:relative;top:10px;width:180px" type="submit" value="Submit">
				</form>
			</div></div>
        
    </div>
</div>

<%@include file="../../apifooter.jsp"%>
