<%@page import="org.apache.commons.lang.StringUtils" %>
<%@page import="com.ebay.cloud.reparo.util.ServletUtils" %>
<%@include file="../../header.jsp"%>
<jsp:include page="../navbar.jsp">
    <jsp:param name="header" value="tools" />
</jsp:include>
<script>

function tessApiExecute(userid, type, inputs){
	//alert(entity);
	//alert(resourceid);
	//alert(type);
	$('#resp').val('executing...');
	$('#exebtn').prop('disabled', true);
	$.ajax({
        type:"POST",
        url :"/reparo/flask/cmscleanupexecute",
        data: JSON.stringify({'userid':userid,'type':type,'inputs':inputs}),
        contentType: "application/json",
        beforeSend:function(){
           
        },
        success:function(data){
        	if(data.status.statusCode == 200) {
        		//var r = JSON.stringify(data.status.message, null, 4);
        		//alert(r);
        		$('#resp').val(data.status.message);
            }else{
            	//alert('tess Api execute failed on type '+type);   
            	$('#resp').val('cms cleanup api execute failed: '+data.status.message);
            } 
        	$('#exebtn').prop('disabled', false);

        },
        complete: function(XMLHttpRequest, textStatus){
        	$('#exebtn').prop('disabled', false);

        },
        error: function(){
        	$('#resp').val('cms cleanup api execute failed');
        	$('#exebtn').prop('disabled', false);

        }
     });	
	
}
</script>

        <div class="box-header" style="background:#EFEFEF">
            <i class="icon-barcode"></i> CMS Cleanup Utility
        </div>
        <div class="box-table">       
	        <div class="content-inner">
		        <input id="userid" type="hidden" name="userid" value="<%=(String)request.getAttribute(LoginUtil.AUTH_COOKIE_NAME)%>">
		        <input id="type" type="hidden" name="type" value="Add">		
		        <table border=0 width="100%">
			        <tr valign=top>
			        	<td><b>Assets/IPs/FQDNs: </b><br/>
			        		<textarea id="inputs" name="inputs" style="width:600px" rows="20" placeholder="ASSET00471597, ASSET00471617" required></textarea>
			        	</td>  
			        </tr>		            
		        </table>
		        <input id="exebtn" class="btn btn-primary" style="position:relative;top:10px;width:180px" onclick="tessApiExecute( $('#userid').val(), $('#type').val() , $('#inputs').val() );" value="Add">
		        <br/>
		        <br/>
		        <br/>
		        <textarea id="resp" name="resp" style="border:none; outline:none; width:400px" rows="5"></textarea>
	        </div>
        </div>
<%@include file="../../apifooter.jsp"%>
