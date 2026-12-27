<%@page import="org.apache.commons.lang.StringUtils" %>
<%@page import="com.ebay.cloud.reparo.util.ServletUtils" %>
<%@page import="com.ebay.cloud.reparo.stateserver.StateServerUtil" %>
<%@include file="../../header.jsp"%>
<jsp:include page="../navbar.jsp">
    <jsp:param name="header" value="tools" />
</jsp:include>
<div class="resultdata">
    <div class="span11" style="margin:4px">
        <div class="box-header" style="background:#EFEFEF">
            <i class="icon-wrench"></i> Mass Query
        </div>
        <div class="box-table"><div class="content-inner">
        Please provide Input as Query Criteria which includes AssetIDs, RackIDs, Serial Number, Ticket Number, and FQDN.
        <br/><br/>
				<form method="POST" action="/reparo/tools/massquery" onsubmit="return validateForm()">
					<table border=0 cellpadding=2 cellspacing=2>
						<tr valign=top>
							<td><b>Search Criteria </b></td>
							<td><textarea name="targets" class="span10" rows="15" placeholder="ASSET00999999,ASSET00999998" required style="width: 500px;"></textarea></td>
						</tr>
						<tr valign=top>
							<td><b>LOM Ping Check</b></td>
						    <td><input type="checkbox" class="custom-control-input" id="lompingcheck" name="lompingcheck" style="display:inline-block;position:relative;bottom:3px; width:auto!important; border:1px solid #ccc" value="True"></td>
						</tr>
						<tr valign=top>
							<td><b>Server Ping Check</b></td>
						    <td><input type="checkbox" class="custom-control-input" id="nodepingcheck" name="nodepingcheck" style="display:inline-block;position:relative;bottom:3px; width:auto!important; border:1px solid #ccc" value="True"></td>
						</tr>
					</table>

					<input class="btn btn-primary" style="position:relative;top:10px;width:180px" type="submit" value="Submit">
				</form>
			</div></div>
        
    </div>
</div>

<%@include file="../../apifooter.jsp"%>
