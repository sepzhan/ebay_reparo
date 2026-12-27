<%@page import="java.util.Map" %>
<%@page import="java.util.Collections" %>
<%@page import="java.util.HashMap" %>
<%@page import="java.util.ArrayList" %>
<%@page import="java.util.TreeSet" %>
<%@page import="org.apache.commons.lang.StringUtils" %>
<%@page import="com.ebay.cloud.reparo.api.data.Entity" %>
<%@page import="com.ebay.cloud.reparo.api.data.EntityResult" %>
<%@page import="com.ebay.cloud.reparo.api.data.EntityResponse" %>
<%@page import="com.ebay.cloud.reparo.config.PaasContext" %>
<%@page import="com.ebay.cloud.reparo.stateserver.StateConstants" %>
<%@page import="com.ebay.cloud.reparo.stateserver.StateServer" %>
<%@page import="com.ebay.cloud.reparo.util.DateUtil" %>
<%@page import="com.ebay.cloud.reparo.multisku.SKUHelper" %>
<%@page import="com.ebay.cloud.reparo.index.SearchIndex" %>
<%@page import="net.sf.json.JSONObject" %>


<%@page import="org.apache.commons.lang.StringUtils" %>
<%@page import="com.ebay.cloud.reparo.util.ServletUtils" %>
<%@page import="com.ebay.cloud.reparo.stateserver.StateServerUtil" %>
<%@include file="../../header.jsp"%>
<jsp:include page="../navbar.jsp">
    <jsp:param name="header" value="tools" />
</jsp:include>



<script type="text/javascript">	
	
    function buildfilterContent() {
    	var filter = "";
    	var id = $('#id').val();
    	var type = $("input[name='type']:checked").val();
    	if(!id){
    		alert("Please give a valid ID for search.");	
    	}else{    	
    		window.location.href = "/reparo/search/assets/hwstatus?filter="+type+":="+id.replace(/:/g,"__");
    	}
    	
    }
    
</script>
<%
ArrayList<String> rackIdList=new ArrayList<String>();
ArrayList<String> assetIdList=new ArrayList<String>();
SearchIndex sindex = (SearchIndex) IndexManager.getInstance().getIndex("", IndexManager.TYPEAHEAD_INDEX);            
if (sindex != null && sindex.getList() != null) {
	for (Entity entity : sindex.getList()) {
		if (IndexManager.RACK.equals(entity.getType())) {
			rackIdList.add(entity.get(StateConstants.RACKID));
		}else if(IndexManager.ASSET.equals(entity.getType())){
			assetIdList.add(entity.getName());			
		}
	}
}
Collections.sort(rackIdList);
Collections.sort(assetIdList);


EntityResponse it = (EntityResponse)pageContext.findAttribute("it");
EntityResult result = (it == null ? null : (it.getResult() == null || it.getResult().getResult() == null || it.getResult().getTotalNum() == 0) ? null : it.getResult());
String skuFilterValue= null;
String rackidFilterValue= null;
String assetidFilterValue= null;
String searchId = "";
if(it!=null){
	String filterString = it.getFilter();
	String[] filters = new String[]{};
	
	if(filterString!=null && filterString.length()>0 && !filterString.equalsIgnoreCase("none")){
		filters = filterString.split(",");
	}
	for (String filter: filters){
		String key = filter.substring(0, filter.indexOf(":"));
		if(key.equalsIgnoreCase("sku")){
			skuFilterValue=filter.substring(filter.indexOf(":=")+2).trim();
			searchId = skuFilterValue;
		}else if(key.equalsIgnoreCase("assetid")){
			assetidFilterValue=filter.substring(filter.indexOf(":=")+2).trim();
			searchId = assetidFilterValue;
		}else if(key.equalsIgnoreCase("rackid")){
			rackidFilterValue=filter.substring(filter.indexOf(":=")+2).trim();
			if(rackidFilterValue.indexOf("__")>-1){
				rackidFilterValue=rackidFilterValue.replaceAll("__", ":");				
			}
			searchId = rackidFilterValue;
		}
	}
}
%>


<div class="resultdata">
    <div class="span11" style="margin:4px">
        <div class="box-header" style="background:#EFEFEF">
            <i class="icon-wrench"></i>Asset HW Status Search
        </div>    
        <div class="box-table"><div class="content-inner">        
        
        <table width="100%" border=0 cellpadding=2 cellspacing=2>
        
        

    <tr id="search0"><td colspan="8">Please select assets with following filters. 
        <hr/></td></tr>
    <tr id="search1" valign=top><td width="8%" nowrap><b>Search By&nbsp;</b></td>
    <td width="22%" align="left">    
<!--<input type="radio" id="sku" name="type" value="sku" checked>SKU</input>-->   
    <input type="radio" id="assetid" name="type" value="assetid" checked>Asset</input>    
	<input type="radio" id="rackid" name="type" value="rackid" <%if(rackidFilterValue!=null){%>checked<%}%>>Rack</input>
    </td> 
	<td width="3%" nowrap><b>ID&nbsp;</b></td> 
	<td width="67%">
     <input id="id" type="text" name="id" style="width: 250px;" placeholder="Enter the Id to search" value="<%=searchId%>">
	
	</td> 
	
    </tr>
    
    
    
    <tr id="search3" >
        <td  align="right" colspan="8"><input class="btn btn-primary" type="button" onclick="buildfilterContent();" value="Search"></td>
    </tr>
    </table>
        
       
        </div></div>
        

<%if(it!=null && it.getFilter()!=null && result!=null){ %>
<hr>
	<div style='overflow:auto; <%if(it.getResult().getTotalNum()>50){%>height:700px;<%}%>'>
	<table id="sTable" class="tablesorter table table-bordered table-striped table-condensed"><thead>		
	    <tr><td colspan="12">	    
	        Filter is <b>"<%=it.getFilter().replaceAll("__",":")%>"</b>.&nbsp;&nbsp;    
	    <b><%=result.getTotalNum()%></b> assets found with this filter.
	    </td></tr>	    
	    <tr><th><input style="display:none" type="checkbox"></th><th>Rack</th><th>Asset</th><th>SKU</th><th>Active Faults</th>
	        <th>Details</th></tr></thead><tbody>
	      
	    <%	    
	    	for (Entity search : result.getResult()) {
	       
	        pageContext.setAttribute("entity", search);
	    %>
	        <tr valign=top >
	        <td><input id="cb_<%=search.get(StateConstants.ASSETID)%>"  value="<%=search.get(StateConstants.ASSETID)%>" type="checkbox"></td>
	        <td nowrap><a id="rackid_<%=search.get(StateConstants.ASSETID)%>" href="/reparo/racks/<%=search.get(StateConstants.RACKID)%>"><%=search.get(StateConstants.RACKID)%></a>
	        <td nowrap>
	        <a href="/reparo/assets/<%=search.get(StateConstants.RACKID)%>/<%=search.get(StateConstants.ASSETID)%>"><%=search.getName()%></a>	        
	        </td>
	        <td nowrap><%=search.get(StateConstants.SKU)%></td>	       	        
	        <td><%=search.get("tags")%></td>
	        <td><%=search.get("allfaults")%></td>	        	      
	        </tr>
	    <%}%>
	</tbody></table>
	</div>
	<br/>		
<%}else if(it!=null && it.getFilter()!=null){%>
<hr>
	<table id="sTable" class="tablesorter table table-bordered table-striped table-condensed"><thead>		
	    <tr><td colspan="12">	    
	        Filter is <b>"<%=it.getFilter().replaceAll("__",":")%>"</b>.&nbsp;&nbsp;    
	    <b>0</b> warm cache candidates found with this filter.
	    </td></tr>	
	    </thead>
	</table>
<%}%>
<br/><br/>
    </div>
</div>

<%@include file="../../apifooter.jsp"%>
