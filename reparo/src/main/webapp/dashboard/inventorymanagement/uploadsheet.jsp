<%@page import="org.apache.commons.lang.StringUtils" %>
<%@page import="com.ebay.cloud.reparo.util.ServletUtils" %>
<%@page import="com.ebay.cloud.reparo.stateserver.StateServerUtil" %>
<%@page import="com.ebay.cloud.reparo.jobs.patchc3hypervisor.PatchingDao" %>
<%@page import="java.util.HashMap" %>
<%@page import="java.util.Map" %>
<%@include file="../../header.jsp"%>
<jsp:include page="../navbar.jsp">
    <jsp:param name="header" value="uploadsheet" />
</jsp:include>
<div class="resultdata">
    <div class="span11" style="margin:4px">
        <div class="box-header" style="background:#EFEFEF">
            <i class="icon-wrench"></i> Upload Sheet
        </div>
        
        <div class="box-table"><div class="content-inner">
        
        <span style="float:right">
		    <a href="/dashboard/inventorymanagement/index.jsp">IH4WS Inventory</a>
		</span>
        
        <form method="POST" action="/UploadInventorySheet" enctype = "multipart/form-data" >
        <br/>
        <table border=0 cellpadding=2 cellspacing=2>       
        <tr valign=top><td><b>Type &nbsp;&nbsp;</b></td><td>
            <select id="ptype" name="ptype">
            <option value="-1">--select type--</option>
            <option value="shipment">Shipment Notification (wisb)</option>
            	<option value="received">Received/Check-in (wiri)</option>
            </select>
        </td></tr>
        </table>
        <br />
        <input type="file" name="file" id="file" />
        <br /><br />
        <input class="btn btn-info" type = "submit" value = "Upload File" name="upload" id="upload"/>
        </form>
        </div></div>

    </div>
</div>

<%@include file="../../apifooter.jsp"%>