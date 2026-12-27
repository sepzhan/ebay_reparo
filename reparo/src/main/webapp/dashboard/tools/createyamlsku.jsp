<%@page import="org.apache.commons.lang.StringUtils" %>
<%@page import="com.ebay.cloud.reparo.util.ServletUtils" %>
<%@include file="../../header.jsp"%>
<jsp:include page="../navbar.jsp">
    <jsp:param name="header" value="tools" />
</jsp:include>
<div class="resultdata">
    <div class="span11 box" style="margin:4px">
        <div class="box-header" style="background:#EFEFEF">
            <i class="icon-barcode"></i> Create SKU from facts.yaml
        </div>
        <div class="box-table"><div class="content-inner">
        Provide payload as input, Reparo tool first validates the payload and gives the name of the SKU if the values in the payload
        matches with the SKU else shows the Create SKU page where it populates the values from the payload. User has to provide the SKU Configuration,
        ServerHWModel and ServerSKU names and hit submit.
        <br/><br/>
        <form method="POST" action="/reparo/tools/createsku" onSubmit="$('body').addClass('loading');">
        <table border=0 cellpadding=2 cellspacing=2>
        <tr valign=top><td><b>Payload</b><br/></td><td>
            <textarea name="payload" class="span11" rows="18" required style="width:500px;"></textarea>
            </td></tr>
        </table>
        <input class="btn btn-primary" style="position:relative;top:10px;width:180px" type="submit" value="Create Sku">
        </form>
        <br/>
        
        </div></div>
    </div>
</div>
<%@include file="../../apifooter.jsp"%>
