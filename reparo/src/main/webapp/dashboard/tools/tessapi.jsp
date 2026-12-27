<%@page import="org.apache.commons.lang.StringUtils" %>
<%@page import="com.ebay.cloud.reparo.util.ServletUtils" %>
<%@include file="../../header.jsp"%>
<jsp:include page="../navbar.jsp">
    <jsp:param name="header" value="tools" />
</jsp:include>
<script>
function getComboA(selectObject) {
    var value = selectObject.value;  
    //alert(value);
    var obj = { assetid: "" };
    if(value == 'TessGetMetadata') {
		var r = JSON.stringify(obj, null, 4);
		$('#payload').val(r);
    }else if(value == 'TessGetPod') {
		var r = JSON.stringify(obj, null, 4);
		$('#payload').val(r);
    }else if(value == 'TessGetScheduledMaintenance') {
		var obj2 = { az: "" , id: "" };
		var r = JSON.stringify(obj2, null, 4);
		$('#payload').val(r);
    }else if(value == 'TessSetScheduledMaintenance') {
		var obj2 = { az: "soak" , payload: { 
			"apiVersion":"fleet.crd.tess.io/v1alpha1",
			"kind":"Maintenance",
			"metadata":{ 
			   "creationTimestamp":"2022-01-18T21:44:27Z",
			   "labels":{ 
			      "fleet.tess.io/maintenance-source":"maf",
			      "fleet.tess.io/maintenance-time":"20211122230000",
			      "infra.tess.io/availability_zone":"soak" 
			   },
			   "name":"maintenance-example-object-reparo3",
			   "namespace":"default" 
			},
			"spec":{ 
			   "contact":{ 
			      "email":"DL-eBay-Cloud-SRE@ebay.com",
			      "owner":"yongrlin",
			      "slack":"#tess-issues" 
			   },
			   "crId":["CHG1314520"],
			   "description":"node running Salt highstate without restart",
			   "planEndTime":"2022-05-18T23:00:00Z",
			   "planStartTime":"2022-05-18T22:00:00Z",
			   "reason":"tessops Nov release train",
			   "scope":[ 
			      { 
			         "az":"soak",
			         "cluster":"99",
			         "selector":{ 
			            "matchExpressions":[ 
			               { 
			                  "key":"infra.tess.io/asset-name",
			                  "operator":"In",
			                  "values":[ 
			                     "asset00653968" 
			                  ] 
			               } 
			            ] 
			         },
			         "type":"computenode" 
			      } 
			   ],
			   "source":"maf",
			   "strategy":"exclusive" 
			} 
			} };
		var r = JSON.stringify(obj2, null, 4);
		$('#payload').val(r);
    }else if(value == 'TessGetAdbList') {
		var obj2 = { env: "" , namespace: "" };
		var r = JSON.stringify(obj2, null, 4);
		$('#payload').val(r);
    }else if(value == 'TessGetAdbStatus') {
		var obj2 = { env: "" , namespace: "", id: "" };
		var r = JSON.stringify(obj2, null, 4);
		$('#payload').val(r);
    }else if(value == 'TessGetSecret') {
		var obj2 = { namespace: "", secretid: "" };
		var r = JSON.stringify(obj2, null, 4);
		$('#payload').val(r);
    }else if(value == 'TessGetAccount') {
		var obj2 = { namespace: "" };
		var r = JSON.stringify(obj2, null, 4);
		$('#payload').val(r);
    }else if(value == 'TessGetGroup') {
		var obj2 = { account: "" };
		var r = JSON.stringify(obj2, null, 4);
		$('#payload').val(r);
    }else if(value == 'TessGetPDB') {
		var obj2 = { clusterid: "" , namespace: "" };
		var r = JSON.stringify(obj2, null, 4);
		$('#payload').val(r);
    }else if(value == 'TessGetHealthMonitor') {
		var obj2 = { clusterid: "" , namespace: "" };
		var r = JSON.stringify(obj2, null, 4);
		$('#payload').val(r);
    }else if(value == 'TessGetPodsByClusterNs') {
		var obj2 = { clusterid: "" , namespace: "" };
		var r = JSON.stringify(obj2, null, 4);
		$('#payload').val(r);
    }else if(value == 'TessGetMembers') {
		var obj2 = { group: "" };
		var r = JSON.stringify(obj2, null, 4);
		$('#payload').val(r);
    }
}
function tessApiExecute(type, payload){
	//alert(type);
	//alert(payload);
	$('#resp').val('executing...');
	$('#exebtn').prop('disabled', true);
	$.ajax({
        type:"POST",
        url :"/reparo/flask/tessapiexecute",
        data: JSON.stringify({'type':type,'payload':payload}),
        contentType: "application/json",
        beforeSend:function(){
        },
        success:function(data){
        	if(data.status.statusCode == 200) {
        		//alert(JSON.stringify(data.status));
        		var r = JSON.stringify(data.filter, null, 4);
        		$('#resp').val('take '+data.status.executionMsec/1000+' secs\n'+r);
            }else{
            	//alert('tess Api execute failed on type '+type);   
            	$('#resp').val('tess Api execute failed: '+data.status.message);
            } 
        	$('#exebtn').prop('disabled', false);

        },
        complete: function(XMLHttpRequest, textStatus){
        	$('#exebtn').prop('disabled', false);
        },
        error: function(){
        	$('#resp').val('tess Api execute failed');
        	$('#exebtn').prop('disabled', false);

        }
     });	
	
}
</script>

<div class="resultdata">
    <div class="span11 box" style="margin:4px">
        <div class="box-header" style="background:#EFEFEF">
            <i class="icon-barcode"></i> Tess API Execution
        </div>
        <div class="box-table"><div class="content-inner">
        
        
        <table border=0 cellpadding=2 cellspacing=2 width="100%">
        
        <tr valign=top ><td><b>Type</b></td><td colspan="3" >
            <select name="type" id="type" style="width:215px" onchange="getComboA(this)">
            <option value="TessGetPod">TessGetPod</option>
            <option value="TessGetMetadata">TessGetMetadata</option>
            <option value="TessGetAdbList">TessGetAdbList</option>
            <option value="TessGetAdbStatus">TessGetAdbStatus</option>
            <option value="TessGetSecret">TessGetSecret</option>
            <option value="TessGetAccount">TessGetAccount</option>
            <option value="TessGetGroup">TessGetGroup</option>
            <option value="TessGetMembers">TessGetMembers</option>
            <option value="TessGetPDB">TessGetPDB</option>
            <option value="TessGetHealthMonitor">TessGetHealthMonitor</option>
            <option value="TessGetPodsByClusterNs">TessGetPodsByClusterNs</option>
            <option value="TessGetScheduledMaintenance">TessGetScheduledMaintenance</option>
            <option value="TessSetScheduledMaintenance">TessSetScheduledMaintenance</option>
            
            </select>
            </td></tr>
        <tr valign=top><td><b>Payload</b><br/></td><td>
            <textarea id="payload" name="payload" style="width:250px" rows="12" required>
{
    "assetid": ""
}
            </textarea>
            </td><td><b>Response</b><br/></td>
          <td>
            <textarea id="resp" name="resp" style="width:600px" rows="20" required>

            </textarea>
            </td>  
            
            </tr>
       
        </table>
        <input id="exebtn" class="btn btn-primary" style="position:relative;top:10px;width:180px" onclick="tessApiExecute( $('#type option:selected').text() , $('#payload').val() );" value="Execute">
        <br/>
        <br/>
        </div></div>
    </div>
</div>
<%@include file="../../apifooter.jsp"%>
