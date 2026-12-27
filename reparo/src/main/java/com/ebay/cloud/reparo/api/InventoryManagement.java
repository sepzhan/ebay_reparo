package com.ebay.cloud.reparo.api;

import java.text.SimpleDateFormat;
import java.util.Calendar;
import java.util.Date;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Arrays;

import javax.servlet.http.HttpServletRequest;
import javax.ws.rs.DefaultValue;
import javax.ws.rs.FormParam;
import javax.ws.rs.GET;
import javax.ws.rs.POST;
import javax.ws.rs.Path;
import javax.ws.rs.PathParam;
import javax.ws.rs.Produces;
import javax.ws.rs.QueryParam;
import javax.ws.rs.core.Context;
import javax.ws.rs.core.HttpHeaders;
import javax.ws.rs.core.Response;
import javax.ws.rs.core.UriInfo;

import org.apache.commons.lang.ArrayUtils;
import org.apache.commons.lang.StringUtils;
import org.apache.commons.lang.Validate;

import com.ebay.cloud.reparo.api.data.Entity;
import com.ebay.cloud.reparo.api.data.EntityResponse;
import com.ebay.cloud.reparo.api.data.EntityResult;
import com.ebay.cloud.reparo.api.data.PaasStatus;
import com.ebay.cloud.reparo.config.PaasContext;
import com.ebay.cloud.reparo.index.IndexManager;
import com.ebay.cloud.reparo.inventorymanagement.InventoryManagementDao;
import com.ebay.cloud.reparo.snow.SnowClient;
import com.ebay.cloud.reparo.snow.service.TraceAndSnowService;
import com.ebay.cloud.reparo.stateserver.StateConstants;
import com.ebay.cloud.reparo.stateserver.StateServer;
import com.ebay.cloud.reparo.stateserver.StateServer.SOURCE;
import com.ebay.cloud.reparo.util.LOG;
import io.swagger.annotations.Api;
import io.swagger.annotations.SwaggerDefinition;
import io.swagger.annotations.Tag;
@SwaggerDefinition(tags = @Tag(name = "Inventory Management",
        description = "Spare-parts inventory: parts check-in/check-out, vendor and SKU part mappings, stock thresholds and alerts, and inventory reports."))
@Api(value = "/inventorymanagement", tags = "Inventory Management")
@Path ("/inventorymanagement")
public class InventoryManagement {
	
	/**
	 * Parts checkin.
	 *
	 * @param partNumber The number of part that just arrived, required field
	 * @param output Optional output type: json | html (default)
	 * @param callback The JSON callback method to be returned with the response object (optional)
	 * @param headers Raw HTTP headers for the request. Typically include:
	 *                - Content-Type: application/json
	 *                - X-Auth-Token or X-EBAY-TF-AUTHORIZATION for authentication
	 * @param request
	 * @param uriInfo
	 * @param action Form parameter: action
	 * @param serialNumber Form parameter: serial
	 * Form parameter: partnumber
	 * @param lot Form parameter: lot
	 * @param category Form parameter: category
	 * @param units Form parameter: units
	 * @param manufacturer Form parameter: manufacturer
	 * @param partFru Form parameter: partfru
	 * @param partSku Form parameter: partsku
	 * @param description Form parameter: description
	 * @param location Form parameter: location
	 * @param purpose Form parameter: purpose
	 * @param comments Form parameter: comment
	 * @param orderNumber Form parameter: ordernumber
	 * @param dcSite Form parameter: dcsite
	 * @param lockerCage Form parameter: lockercage
	 * @param rackShelf Form parameter: rackshelf
	 * @param shipDate Form parameter: shipdate
	 * @param trackingNumber Form parameter: trackingnumber
	 * @param inventoryType Form parameter: inventorytype
	 * @param serverSku Form parameter: serversku
	 * @param vendor Form parameter: vendor
	 * @param vendorPartNumber Form parameter: vendorpartnumber
	 * @param vendorAltPartNumber Form parameter: vendoraltpartnumber
	 * @param subtype1 Form parameter: subtype1
	 * @param subtype2 Form parameter: subtype2
	 * @param subtype3 Form parameter: subtype3
	 * @param subtype4 Form parameter: subtype4
	 * @param subtype5 Form parameter: subtype5
	 * @param subtype6 Form parameter: subtype6
	 * @param subtype7 Form parameter: subtype7
	 * @param subtype8 Form parameter: subtype8
	 * @param subtype9 Form parameter: subtype9
	 * @param subtype10 Form parameter: subtype10
	 * @param subtype11 Form parameter: subtype11
	 * @param subtype12 Form parameter: subtype12
	 * @param subtype13 Form parameter: subtype13
	 * @param subtype14 Form parameter: subtype14
	 * @param subtype15 Form parameter: subtype15
	 * @param subtype16 Form parameter: subtype16
	 * @param subtype17 Form parameter: subtype17
	 * @param subtype18 Form parameter: subtype18
	 * @response.representation.200.mediaType application/json
	 * @return the json status object
	 */
	@POST
	@Path("partscheckin")
	@Produces("application/json")
	public Response partsCheckin(
			@FormParam("action") String action,
			@FormParam("serial") String serialNumber,
			@FormParam("partnumber") String partNumber,
			@FormParam("lot") String lot,
			@FormParam("category") String category,
			@FormParam("units") String units,
			@FormParam("manufacturer") String manufacturer,
			@FormParam("partfru") String partFru,
			@FormParam("partsku") String partSku,
			@FormParam("description") String description,
			@FormParam("location") String location,
			@FormParam("purpose") String purpose,
			@FormParam("comment") String comments,
			@FormParam("ordernumber") String orderNumber,
			@FormParam("dcsite") String dcSite,
			@FormParam("lockercage") String lockerCage,
			@FormParam("rackshelf") String rackShelf,
			@FormParam("shipdate") String shipDate,
			@FormParam("trackingnumber") String trackingNumber,
			@FormParam("inventorytype") String inventoryType,
			@FormParam("serversku") String serverSku,
			@FormParam("vendor") String vendor,
			@FormParam("vendorpartnumber") String vendorPartNumber,
			@FormParam("vendoraltpartnumber") String vendorAltPartNumber,
			@FormParam("subtype1") String subtype1,
			@FormParam("subtype2") String subtype2,
			@FormParam("subtype3") String subtype3,
			@FormParam("subtype4") String subtype4,
			@FormParam("subtype5") String subtype5,
			@FormParam("subtype6") String subtype6,
			@FormParam("subtype7") String subtype7,
			@FormParam("subtype8") String subtype8,
			@FormParam("subtype9") String subtype9,
			@FormParam("subtype10") String subtype10,
			@FormParam("subtype11") String subtype11,
			@FormParam("subtype12") String subtype12,
			@FormParam("subtype13") String subtype13,
			@FormParam("subtype14") String subtype14,
			@FormParam("subtype15") String subtype15,
			@FormParam("subtype16") String subtype16,
			@FormParam("subtype17") String subtype17,
			@FormParam("subtype18") String subtype18,
			@QueryParam("output") String output,
			@QueryParam("callback") String callback,
			@Context HttpHeaders headers, 
			@Context HttpServletRequest request,
			@Context UriInfo uriInfo) {

		EntityResponse r = new EntityResponse("addPart", partNumber, uriInfo, headers, request);
		String user = r.getUser();
		try {
			String msg = null;
			String status = "available";
			String inventorySubtype = "";
			if (StringUtils.isNotBlank(subtype1)) {
				inventorySubtype += subtype1 + "; ";
			}
			if (StringUtils.isNotBlank(subtype2)) {
				inventorySubtype += subtype2 + "; ";
			}
			if (StringUtils.isNotBlank(subtype3)) {
				inventorySubtype += subtype3 + "; ";
			}
			if (StringUtils.isNotBlank(subtype4)) {
				inventorySubtype += subtype4 + "; ";
			}
			if (StringUtils.isNotBlank(subtype5)) {
				inventorySubtype += subtype5 + "; ";
			}
			if (StringUtils.isNotBlank(subtype6)) {
				inventorySubtype += subtype6 + "; ";
			}
			if (StringUtils.isNotBlank(subtype7)) {
				inventorySubtype += subtype7 + "; ";
			}
			if (StringUtils.isNotBlank(subtype8)) {
				inventorySubtype += subtype8 + "; ";
			}
			if (StringUtils.isNotBlank(subtype9)) {
				inventorySubtype += subtype9 + "; ";
			}
			if (StringUtils.isNotBlank(subtype10)) {
				inventorySubtype += subtype10 + "; ";
			}
			if (StringUtils.isNotBlank(subtype11)) {
				inventorySubtype += subtype11 + "; ";
			}
			if (StringUtils.isNotBlank(subtype12)) {
				inventorySubtype += subtype12 + "; ";
			}
			if (StringUtils.isNotBlank(subtype13)) {
				inventorySubtype += subtype13 + "; ";
			}
			if (StringUtils.isNotBlank(subtype14)) {
				inventorySubtype += subtype14 + "; ";
			}
			if (StringUtils.isNotBlank(subtype15)) {
				inventorySubtype += subtype15 + "; ";
			}
			if (StringUtils.isNotBlank(subtype16)) {
				inventorySubtype += subtype16 + "; ";
			}
			if (StringUtils.isNotBlank(subtype17)) {
				inventorySubtype += subtype17 + "; ";
			}
			if (StringUtils.isNotBlank(subtype18)) {
				inventorySubtype += subtype18 + "; ";
			}
			if (StringUtils.isNotBlank(inventorySubtype)) {
				inventorySubtype = inventorySubtype.substring(0, inventorySubtype.length()-2);
			}
			
			if (StringUtils.equalsIgnoreCase(action, "create")) {				
				//check if entry already exists in parts table, add/update accordingly
				if (!InventoryManagementDao.partExistsInDB(serialNumber)) {
					InventoryManagementDao.partCheckinInsert(partNumber, serialNumber, lot, category, units, manufacturer, description, status, location, user, purpose, comments, orderNumber, dcSite, lockerCage, rackShelf, shipDate, trackingNumber, inventoryType, inventorySubtype);
				} else {
					if (!InventoryManagementDao.installedInDB(serialNumber)) {
						InventoryManagementDao.partCheckinUpdate(partNumber, serialNumber, lot, category, units, manufacturer, description, status, location, user, purpose, comments, orderNumber, dcSite, lockerCage, rackShelf, shipDate, trackingNumber, inventoryType, inventorySubtype);
					} else {
						msg = "Part: " + serialNumber + " is already installed, cannot check-in again";
					}
				}				
				if (StringUtils.isNotBlank(partNumber)) {
					//check if entry already exists in vendor-manufacturer mapping table, add/update accordingly
					if (!InventoryManagementDao.vendorMappingExistsInDB(partNumber)) {
						InventoryManagementDao.mapVendorManufacturerInsert(vendor, vendorPartNumber, vendorAltPartNumber, manufacturer, partNumber, user, partFru, partSku);
					} else {
						InventoryManagementDao.mapVendorManufacturerUpdate(vendor, vendorPartNumber, vendorAltPartNumber, manufacturer, partNumber, user, partFru, partSku);
					}
					
					if (StringUtils.isNotBlank(serverSku)) {
						//check if entry already exists in part-sku mapping table
						String oldSku = InventoryManagementDao.getExistingPartSkuMapping(partNumber);
						if (StringUtils.isBlank(oldSku)) {
							InventoryManagementDao.mapPartSku(serverSku, partNumber, user);
						} else {
							String[] skus = serverSku.split("[\\s;]+");
							String newSku = oldSku;
							for (String s: skus) {
								if (!newSku.contains(s)) {
									newSku += "; " + s;
								}
							}
							if (!StringUtils.equalsIgnoreCase(oldSku, newSku)) {
								InventoryManagementDao.updatePartSkuMapping(newSku, partNumber, user);
							}
						}
					}
				}
				if (StringUtils.isBlank(msg)) {
					msg = "Part check-in successful: " + serialNumber;
				}
				
			} else if (StringUtils.equalsIgnoreCase(action, "delete")) {
				InventoryManagementDao.deletePart(serialNumber);
				msg = "Part deletion successful: " + serialNumber;
			}
			Entity details = new Entity(Entity.INVENTORY_SERVICE, "partCheckin", partNumber);
			r.setResult(new EntityResult(details));
			r.setStatusMessage(PaasStatus.OK, msg);
		} catch (Exception e) {
			LOG.ERROR(this, e, "Failed to check-in part in DB: "+ partNumber + ". " + uriInfo.getPath());
			return r.finish(output, callback, "/dashboard/inventorymanagement/partscheckin.jsp", e);
		}

		return r.finish(output, callback, "/dashboard/inventorymanagement/partscheckin.jsp");
	}
	
	/**
	 * Parts checkout.
	 *
	 * @param serialNumber Part SN that is installed, required field
	 * @param ticket SCTASK number, required field
	 * @param output Optional output type: json | html (default)
	 * @param callback The JSON callback method to be returned with the response object (optional)
	 * @param headers Raw HTTP headers for the request. Typically include:
	 *                - Content-Type: application/json
	 *                - X-Auth-Token or X-EBAY-TF-AUTHORIZATION for authentication
	 * @param request
	 * @param uriInfo
	 * Form parameter: serial
	 * @param assetid Form parameter: assetid
	 * @param forceop Form parameter: forceop
	 * @response.representation.200.mediaType application/json
	 * @return the json status object
	 */
	@POST
	@Path("partscheckout")
	@Produces("application/json")
	public Response partsCheckout(
			@FormParam("serial") String serialNumber,
			@FormParam("assetid") String assetid,
			@FormParam("ticket") String ticket,
			@FormParam("forceop") String forceop,
			@QueryParam("output") String output,
			@QueryParam("callback") String callback,
			@Context HttpHeaders headers, 
			@Context HttpServletRequest request,
			@Context UriInfo uriInfo) {

		EntityResponse r = new EntityResponse("installPart", serialNumber, uriInfo, headers, request);
		try {
			String msg = null;
			String sku = null;
			String user = r.getUser();
			String sn = null;
			String model = null;
			String manufacturer = null;
			String rlocation = null;

			Entity details = new Entity(Entity.INVENTORY_SERVICE, "partCheckout", serialNumber);
			if (InventoryManagementDao.partExistsInDB(serialNumber)) {
				if (!InventoryManagementDao.installedInDB(serialNumber)) {
					
					if (StringUtils.isBlank(ticket)) {
						IndexManager indexManager = IndexManager.getInstance();
						EntityResult tresult = indexManager.tickets(indexManager.getMaster(), assetid, true);
						String resTicket = null;
						if (tresult != null && tresult.getTotalNum() > 0) {
							for (Entity aeticket : tresult.getResult()) {
								if (aeticket.contains("l1task_number")) {
									resTicket = aeticket.get("l1task_number");
									Entity pticket = TraceAndSnowService.getService().getScTaskTicketDetails(resTicket);
									if (pticket != null) {
										if (pticket.contains("type") && pticket.contains("assigned_group") &&
												StringUtils.equalsIgnoreCase(pticket.get("type"), "Hardware remediation") && 
												StringUtils.equalsIgnoreCase(pticket.get("assigned_group"), "DL-eBay-Ops-DCTS-SNow-HWRemediationACL")) {
											ticket = resTicket;
											break;
										}
									}
								}
							}
						}
					}
					if (StringUtils.isBlank(assetid)) {
						assetid = SnowClient.getService().queryAssetByNumber(ticket);
						/*Entity pticket = TraceAndSnowService.getService().getScTaskTicketDetails(ticket);
						if (pticket != null) {
							if (pticket.contains("title")) {
								String title = pticket.get("title");
								if (title.contains("ASSET00")) {
									assetid = title.substring(title.indexOf("ASSET00"), title.indexOf("ASSET00")+13);
								}
							}
						}*/
					}
					
					boolean checkout = true;
					if (StringUtils.isBlank(assetid) || StringUtils.isBlank(ticket)) {
						checkout = false;
					}
					
					if (checkout) {
						//fetch asset details from CMS
						Entity esku = StateServer.getInstance().skuOnAsset(assetid, StateServer.SOURCE.DEFAULT);
						if (esku != null) {
							sku = esku.getName();
						}
						String rack = StateServer.getInstance().getRack(assetid, SOURCE.DEFAULT);
						EntityResult result = StateServer.getInstance().asset(rack, assetid, StateServer.SOURCE.DEFAULT);
						Entity asset = result.getSingle();
						sn = asset.get(StateConstants.SERIAL);
						model = asset.get(StateConstants.MODEL);
						manufacturer = asset.get(StateConstants.MANUFACTURER);
						rlocation = asset.get(StateConstants.LOCATIONCODE);
						
						if (!StringUtils.equalsIgnoreCase(forceop, "true")) {
							int yrs = PaasContext.getIntProperty("ih4ws." + manufacturer.toLowerCase() + ".oow.criteria", -3);
							String createTimeStr = StateServer.getInstance().getAssetCreatedTime(assetid, SOURCE.DEFAULT);
							long msec = Long.parseLong(createTimeStr);
							Date temp = new Date(msec);
							
							SimpleDateFormat formatter = new SimpleDateFormat("yyyy-MM-dd HH:mm:ss");
							String actual = formatter.format(temp);
							Date actualDate = formatter.parse(actual);

							Calendar nowDate = Calendar.getInstance();
							nowDate.add(Calendar.YEAR, yrs);
							Date d = nowDate.getTime();
							String limit = formatter.format(d);
							Date todate = formatter.parse(limit);

							boolean oow = false;
							HashSet<String> criteria = PaasContext.getSetProperty("ih4ws." + manufacturer.toLowerCase() + ".iw.part.allocation");
							if (actualDate.before(todate)) {
								oow = true;
								criteria = PaasContext.getSetProperty("ih4ws." + manufacturer.toLowerCase() + ".oow.part.allocation");
							}

							String subtype = InventoryManagementDao.getPartSubtype(serialNumber);
							String[] subtypes = subtype.split("[\\s;]+");
							List<String> stlist = Arrays.asList(subtypes);

							boolean match = false;
							for (String st : criteria) {
								//if (stlist.contains(st)) {
								for (String s : stlist) {
									if (StringUtils.equalsIgnoreCase(s, st)) {
										match = true;
										break;
									}
								}
								if (match) {
									break;
								}
							}
							if (!match) {
								checkout = false;
							}
						}						
					}

					if (checkout) {
						InventoryManagementDao.updateInstalledParts(serialNumber, null, user, user, assetid, 
								sn, model, manufacturer, rlocation, sku, ticket);
						InventoryManagementDao.updatePartStatus(serialNumber, "installed");
						msg = "Part check-out successful: " + serialNumber;
					} else {
						if (StringUtils.isBlank(assetid)) {
							msg = "Unable to fetch assetid from ticket " + ticket;
						} else if (StringUtils.isBlank(ticket)) {
							msg = "Unable to fetch L1 ticket for asset " + assetid;
						} else {
							msg = "Part allocation criteria not met, checkout failed.";
						}
					}
				} else {
					String tmsg = "";
					String iticket = InventoryManagementDao.getTicket(serialNumber);
					if (StringUtils.isNotBlank(iticket)) {
						tmsg = ", refer ticket: " + iticket;
						details.set("ticket", iticket);
					}
					msg = "Part is already installed, SN: " + serialNumber + tmsg;
				}
			} else {
				msg = "Part not found: " + serialNumber;
			}
			r.setResult(new EntityResult(details));
			r.setStatusMessage(PaasStatus.OK, msg);
		} catch (Exception e) {
			LOG.ERROR(this, e, "Failed to check-out part in DB: "+ serialNumber + ". " + uriInfo.getPath());
			return r.finish(output, callback, "/dashboard/inventorymanagement/partscheckout.jsp", e);
		}

		return r.finish(output, callback, "/dashboard/inventorymanagement/partscheckout.jsp");
	}
	
	/**
	 * Update Ticket.
	 *
	 * @param serialNumber Part SN that is installed, required field
	 * @param ticket SCTASK number, required field
	 * @param output Optional output type: json | html (default)
	 * @param callback The JSON callback method to be returned with the response object (optional)
	 * @param headers Raw HTTP headers for the request. Typically include:
	 *                - Content-Type: application/json
	 *                - X-Auth-Token or X-EBAY-TF-AUTHORIZATION for authentication
	 * @param request
	 * @param uriInfo
	 * Form parameter: serial
	 * @param assetid Form parameter: assetid
	 * @response.representation.200.mediaType application/json
	 * @return the json status object
	 */
	@POST
	@Path("updateticket")
	@Produces("application/json")
	public Response updateTicket(
			@FormParam("serial") String serialNumber,
			@FormParam("assetid") String assetid,
			@FormParam("ticket") String ticket,
			@QueryParam("output") String output,
			@QueryParam("callback") String callback,
			@Context HttpHeaders headers,
			@Context HttpServletRequest request,
			@Context UriInfo uriInfo) {

		EntityResponse r = new EntityResponse("updateTicket", serialNumber, uriInfo, headers, request);
		try {
			String msg = null;

			if (InventoryManagementDao.partExistsInDB(serialNumber)) {
				if (InventoryManagementDao.installedInDB(serialNumber)) {
					if (StringUtils.isBlank(assetid) && StringUtils.isBlank(ticket)) {
						msg = "Asset/Ticket values not provided for updating: " + serialNumber;
					} else {
						InventoryManagementDao.updateTicket(serialNumber, r.getUser(), assetid, ticket);
						msg = "Updated asset/ticket for: " + serialNumber;
					}
				} else {
					msg = "Part is not installed yet, SN: " + serialNumber;
				}
			} else {
				msg = "Part not found: " + serialNumber;
			}
			Entity details = new Entity(Entity.INVENTORY_SERVICE, "updateTicket", serialNumber);
			r.setResult(new EntityResult(details));
			r.setStatusMessage(PaasStatus.OK, msg);
		} catch (Exception e) {
			LOG.ERROR(this, e, "Failed to update ticket in DB: "+ serialNumber + ". " + uriInfo.getPath());
			return r.finish(output, callback, "/dashboard/inventorymanagement/updateticket.jsp", e);
		}

		return r.finish(output, callback, "/dashboard/inventorymanagement/updateticket.jsp");
	}
	
	/**
	 * Set Parts Threshold.
	 *
	 * @param output Optional output type: json | html (default)
	 * @param callback The JSON callback method to be returned with the response object (optional)
	 * @param headers Raw HTTP headers for the request. Typically include:
	 *                - Content-Type: application/json
	 *                - X-Auth-Token or X-EBAY-TF-AUTHORIZATION for authentication
	 * @param request
	 * @param uriInfo
	 * @param partNumber Form parameter: partnumber
	 * @param region Form parameter: region
	 * @param manufacturer Form parameter: manufacturer
	 * @param description Form parameter: description
	 * @param wiri Form parameter: wiri
	 * @param wisb Form parameter: wisb
	 * @param threshold Form parameter: threshold
	 * @param enable Form parameter: enable
	 * @param reason Form parameter: reason
	 * @response.representation.200.mediaType application/json
	 * @return the json status object
	 */
	@POST
	@Path("setthreshold")
	@Produces("application/json")
	public Response setThreshold(
			@FormParam("partnumber") String partNumber,
			@FormParam("region") String region,
			@FormParam("manufacturer") String manufacturer,
			@FormParam("description") String description,
			@FormParam("wiri") String wiri,
			@FormParam("wisb") String wisb,
			@FormParam("threshold") String threshold,
			@FormParam("enable") String enable,
			@FormParam("reason") String reason,
			@QueryParam("output") String output,
			@QueryParam("callback") String callback,
			@Context HttpHeaders headers,
			@Context HttpServletRequest request,
			@Context UriInfo uriInfo) {

		EntityResponse r = new EntityResponse("setPartThreshold", partNumber, uriInfo, headers, request);
		try {
			String msg = null;
			String user = r.getUser();
			Validate.notEmpty(region, "Region cannot be empty");
			LOG.INFO(this, "Set threshold action triggered by: " +  user);
			String senable = "";
			if (StringUtils.isBlank(enable)) {
				senable = "disabled";
			} else {
				senable = "enabled";
			}
			if (StringUtils.isBlank(manufacturer) && InventoryManagementDao.vendorMappingExistsInDB(partNumber)) {
				manufacturer = InventoryManagementDao.getManufacturer(partNumber);
			}
			//int wiri = InventoryManagementDao.getPartCount(partNumber, region);

			if (InventoryManagementDao.existsInStockAlertTable(partNumber, region)) {
				InventoryManagementDao.updateStockAlertTable(partNumber, region, manufacturer, description, wiri, wisb, threshold, senable, reason, user);
				msg = "Updated part threshold for: " + partNumber;
			} else {
				InventoryManagementDao.insertStockAlertTable(partNumber, region, manufacturer, description, wiri, wisb, threshold, senable, reason, user);
				msg = "Inserted part threshold for: " + partNumber;
			}
			Entity details = new Entity(Entity.INVENTORY_SERVICE, "partCheckout", partNumber);
			r.setResult(new EntityResult(details));
			r.setStatusMessage(PaasStatus.OK, msg);
		} catch (Exception e) {
			LOG.ERROR(this, e, "Failed to insert/update part threshold in DB: "+ partNumber + ". " + uriInfo.getPath());
			return r.finish(output, callback, "/dashboard/inventorymanagement/inventoryalert.jsp", e);
		}

		return r.finish(output, callback, "/dashboard/inventorymanagement/inventoryalert.jsp");
	}
	
	/**
	 * Vendor-Manufacturer Parts Mapping.
	 *
	 * @param action The DB action user wants to trigger
	 * @param manufacturer The part's manufacturer
	 * @param partNumber The manufacturer part number
	 * @param vendor The vendor
	 * @param vendorPartNumber The vendor part number
	 * @param vendorAltPartNumber The vendor alternate part number
	 * @param output Optional output type: json | html (default)
	 * @param callback The JSON callback method to be returned with the response object (optional)
	 * @param headers Raw HTTP headers for the request. Typically include:
	 *                - Content-Type: application/json
	 *                - X-Auth-Token or X-EBAY-TF-AUTHORIZATION for authentication
	 * @param request
	 * @param uriInfo
	 * Form parameter: mpartnumber
	 * @param partFru Form parameter: partfru
	 * @param partSku Form parameter: partsku
	 * Form parameter: vendorpartnumber
	 * Form parameter: vendoraltpartnumber
	 * @response.representation.200.mediaType application/json
	 * @return the json status object
	 */
	@POST
	@Path("vendormapping")
	@Produces("application/json")
	public Response vendorMapping(
			@FormParam("action") String action,
			@FormParam("manufacturer") String manufacturer,
			@FormParam("mpartnumber") String partNumber,
			@FormParam("partfru") String partFru,
			@FormParam("partsku") String partSku,
			@FormParam("vendor") String vendor,
			@FormParam("vendorpartnumber") String vendorPartNumber,
			@FormParam("vendoraltpartnumber") String vendorAltPartNumber,
			@QueryParam("output") String output,
			@QueryParam("callback") String callback,
			@Context HttpHeaders headers,
			@Context HttpServletRequest request,
			@Context UriInfo uriInfo) {

		EntityResponse r = new EntityResponse("vendorMapping", partNumber, uriInfo, headers, request);
		String user = r.getUser();
		try {
			String msg = null;
			if (StringUtils.equalsIgnoreCase(action, "create")) {
				if (!InventoryManagementDao.vendorMappingExistsInDB(partNumber)) {
					InventoryManagementDao.mapVendorManufacturerInsert(vendor, vendorPartNumber, vendorAltPartNumber, manufacturer, partNumber, user, partFru, partSku);
					msg = "Created Vendor-Manufacturer parts mapping successfully";
				} else {
					msg = "Vendor-Manufacturer mapping for the given PartNumber already exists in DB";
				}
			} else if (StringUtils.equalsIgnoreCase(action, "update")) {
				InventoryManagementDao.mapVendorManufacturerUpdate(vendor, vendorPartNumber, vendorAltPartNumber, manufacturer, partNumber, user, partFru, partSku);
				msg = "Updated Vendor-Manufacturer parts mapping successfully";
			}

			Entity details = new Entity(Entity.INVENTORY_SERVICE, "vendorMapping", action);
			r.setResult(new EntityResult(details));
			r.setStatusMessage(PaasStatus.OK, msg);
		} catch (Exception e) {
			LOG.ERROR(this, e, "Vendor-Manufacturer parts mapping failed: "+ action + ". " + uriInfo.getPath());
			return r.finish(output, callback, "/dashboard/inventorymanagement/vendormapping.jsp", e);
		}

		return r.finish(output, callback, "/dashboard/inventorymanagement/vendormapping.jsp");
	}

	/**
	 * View vendor-manufacturer mapping report.
	 *
	 * @param output Optional output type: json | html (default)
	 * @param callback The JSON callback method to be returned with the response object (optional)
	 * @param headers Raw HTTP headers for the request. Typically include:
	 *                - Content-Type: application/json
	 *                - X-Auth-Token or X-EBAY-TF-AUTHORIZATION for authentication
	 * @param request
	 * @param uriInfo
	 * @response.representation.200.mediaType application/json
	 * @return the json status object
	 */
	@GET
	@Path("viewvendormapping")
	@Produces("application/json")
	public Response viewVendorMapping(
			@QueryParam("output") String output,
			@QueryParam("callback") String callback,
			@Context HttpHeaders headers,
			@Context HttpServletRequest request,
			@Context UriInfo uriInfo) {

		EntityResponse r = new EntityResponse("viewVendorMapping", null, uriInfo, headers, request);
		try {
			List<Entity> mappings = InventoryManagementDao.viewExistingVendorMapping();
			r.setResult(new EntityResult(mappings));
			r.getStatus().setStatusCode(PaasStatus.OK);
			r.getStatus().setMessage(mappings.isEmpty() ? "no-data" : "ok");
		} catch (Exception e) {
			LOG.ERROR(this, e, "View vendor-manufacturer mapping failed: " + uriInfo.getPath());
			return r.finish(output, callback, "/dashboard/inventorymanagement/viewvendormapping.jsp", e);
		}

		return r.finish(output, callback, "/dashboard/inventorymanagement/viewvendormapping.jsp");
	}

	/**
	 * View part-sku mapping report.
	 *
	 * @param callback The JSON callback method to be returned with the response object (optional)
	 * @param headers Raw HTTP headers for the request. Typically include:
	 *                - Content-Type: application/json
	 *                - X-Auth-Token or X-EBAY-TF-AUTHORIZATION for authentication
	 * @param request
	 * @param uriInfo
	 * @response.representation.200.mediaType application/json
	 * @return the json status object
	 */
	@GET
	@Path("viewskumapping")
	@Produces("application/json")
	public Response viewSkuMapping(
			@QueryParam("callback") String callback,
			@Context HttpHeaders headers,
			@Context HttpServletRequest request,
			@Context UriInfo uriInfo) {

		EntityResponse r = new EntityResponse("viewSkuMapping", null, uriInfo, headers, request);
		try {
			List<Entity> mappings = InventoryManagementDao.viewExistingSkuMapping();
			r.setResult(new EntityResult(mappings));
			r.getStatus().setStatusCode(PaasStatus.OK);
			r.getStatus().setMessage(mappings.isEmpty() ? "no-data" : "ok");
		} catch (Exception e) {
			LOG.ERROR(this, e, "View part-sku mapping failed: " + uriInfo.getPath());
			return r.finish("json", callback, null, e);
		}

		return r.finish("json", callback, null);
	}
	
	/**
	 * Parts-Sku Mapping.
	 *
	 * @param action The DB action user wants to trigger
	 * @param partNumber The manufacturer part number
	 * @param sku The sku name
	 * @param output Optional output type: json | html (default)
	 * @param callback The JSON callback method to be returned with the response object (optional)
	 * @param headers Raw HTTP headers for the request. Typically include:
	 *                - Content-Type: application/json
	 *                - X-Auth-Token or X-EBAY-TF-AUTHORIZATION for authentication
	 * @param request
	 * @param uriInfo
	 * Form parameter: partnumber
	 * @response.representation.200.mediaType application/json
	 * @return the json status object
	 */
	@POST
	@Path("partskumapping")
	@Produces("application/json")
	public Response partSkuMapping(
			@FormParam("action") String action,
			@FormParam("partnumber") String partNumber,
			@FormParam("sku") String sku,
			@QueryParam("output") String output,
			@QueryParam("callback") String callback,
			@Context HttpHeaders headers,
			@Context HttpServletRequest request,
			@Context UriInfo uriInfo) {

		EntityResponse r = new EntityResponse("partSkuMapping", partNumber, uriInfo, headers, request);
		String user = r.getUser();
		try {
			String msg = null;
			String oldSku = InventoryManagementDao.getExistingPartSkuMapping(partNumber);
			if (StringUtils.equalsIgnoreCase(action, "create")) {
				if (StringUtils.isBlank(oldSku)) {
					InventoryManagementDao.mapPartSku(sku, partNumber, user);
					msg = "Created Part-Sku mapping successfully";
				} else {
					String[] skus = sku.split("[\\s;]+");
					String newSku = oldSku;
					for (String s: skus) {
						if (!newSku.contains(s)) {
							newSku += "; " + s;
						}
					}
					if (!StringUtils.equalsIgnoreCase(oldSku, newSku)) {
						InventoryManagementDao.updatePartSkuMapping(newSku, partNumber, user);
						msg = "Updated existing Part-Sku mapping";
					} else {
						msg = "This Part-Sku mapping already exists in DB";
					}
				}
			} else if (StringUtils.equalsIgnoreCase(action, "delete")) {
				int res = 0;
				if (StringUtils.equalsIgnoreCase(oldSku, sku)) {
					res = InventoryManagementDao.deletePartSkuMapping(sku, partNumber);					
				} else {
					String[] skus = sku.split("[\\s;]+");
					/*if (skus.length == 1) {
						if (!oldSku.contains(sku)) {
							msg = "Mapping not found";
						}
					}*/
					String[] newskus = oldSku.split("[\\s;]+");
					for (String s : skus) {
						newskus = (String[]) ArrayUtils.removeElement(newskus, s);
					}
					String newSku = null;
					for (String s : newskus) {
						if (StringUtils.isBlank(newSku)) {
							newSku = s;
						} else {
							if (!newSku.contains(s)) {
								newSku += "; " + s;
							}
						}
					}
					if (StringUtils.isNotBlank(newSku)) {
						res = InventoryManagementDao.updatePartSkuMapping(newSku, partNumber, user);
					} else {
						res = InventoryManagementDao.deletePartFromMapping(partNumber);
					}
				}
				if(res>0) {
					msg = "Deleted Part-Sku mapping successfully";
				}else if(res==0) {
					msg = "No Part-Sku mapping deleted as no matched entries found with "+sku+" in "+oldSku+" for "+partNumber;
				}else {
					msg = "Delete Part-Sku mapping failed";
				}
			}
			Entity details = new Entity(Entity.INVENTORY_SERVICE, "partSkuMapping", action);
			r.setResult(new EntityResult(details));
			r.setStatusMessage(PaasStatus.OK, msg);
		} catch (Exception e) {
			LOG.ERROR(this, e, "Part-Sku mapping failed: "+ action + ". " + uriInfo.getPath());
			return r.finish(output, callback, "/dashboard/inventorymanagement/partskumapping.jsp", e);
		}

		return r.finish(output, callback, "/dashboard/inventorymanagement/partskumapping.jsp");
	}
	
	/**
     * Generate custom report.
     *
     * @param filter   Filter the parts based on the conditions
     * @param output   Optional output type: json | html (default)
     * @param callback   The JSON callback method to be returned with the response object (optional)
     * @param headers Raw HTTP headers for the request. Typically include:
     *                - Content-Type: application/json
     *                - X-Auth-Token or X-EBAY-TF-AUTHORIZATION for authentication
     * @param request
     * @param uriInfo
     * @param skip Optional query parameter: 0
     * @param limit Optional query parameter: 1000
     * @response.representation.200.mediaType application/json
     * @return the json status object
     */
    @GET
    @Path("customreport")
    @Produces("application/json")
    public Response customReport(
        @QueryParam("filter") String filter,
        @DefaultValue("0") @QueryParam("skip") int skip, 
        @DefaultValue("1000") @QueryParam("limit") int limit,
        @QueryParam("output") String output,
        @QueryParam("callback") String callback,
        @Context HttpHeaders headers,
        @Context HttpServletRequest request,
        @Context UriInfo uriInfo)
    {
        EntityResponse r = new EntityResponse("customreport", null, uriInfo, headers, request);
        try {
            EntityResult customReport = null;
            if (StringUtils.isNotBlank(filter)) {
                List<Entity> eList = InventoryManagementDao.customReport(filter);
				if (eList.isEmpty()) {
					String fallbackFilter = getDashlessSerialFallbackFilter(filter);
					if (fallbackFilter != null) {
						eList = InventoryManagementDao.customReport(fallbackFilter);
					}
				}
                int total = eList.size();
                if (limit > total) {
                	limit = total;
                }
                List<Entity> fList= eList.subList(skip, limit);
                customReport = new EntityResult(fList);
                filter = filter.replaceAll(",", " && ");
                /*if (filter.contains("\n")) { // if searching multiple SNs
                	filter = filter.replaceAll("\n", ",");
                } else if (filter.contains(" ")) {
                	filter = filter.replaceAll(" ", ",");
                }*/

                int pending = InventoryManagementDao.getCount("pending", null);
                int available = InventoryManagementDao.getCount("available", null);
                int curinstalled = InventoryManagementDao.getCount("installed", "no");
                int allinstalled = InventoryManagementDao.getCount("installed", "yes");
                
                Entity e = new Entity("metrics", null, null);
                e.set("filter", filter);
                e.set("pending", String.valueOf(pending));
                e.set("available", String.valueOf(available));
                e.set("curinstalled", String.valueOf(curinstalled));
                e.set("allinstalled", String.valueOf(allinstalled));
                e.set("total", Integer.toString(total));
                e.set("skip", Integer.toString(skip));
                e.set("limit", Integer.toString(limit));
                
                customReport.setMetadata(e);
                r.setResult(customReport);
                r.getStatus().setStatusCode(PaasStatus.OK);
                r.getStatus().setMessage(filter);
            } else {
                r.setResult(new EntityResult());
                r.getStatus().setStatusCode(PaasStatus.OK);
                r.getStatus().setMessage("no-filter");
            }          
        } catch (Exception e) {
            LOG.ERROR(this, e, "Custom inventory report failure: " + uriInfo.getPath());
            return r.finish(output, callback, "/dashboard/inventorymanagement/customreport.jsp", e);
        }

        return r.finish(output, callback, "/dashboard/inventorymanagement/customreport.jsp");
    }
    
    static String getDashlessSerialFallbackFilter(String filter) {
        Map<String, String> filters = EntityResult.splitToMap(filter);
        String serial = filters.get("serial");
        if (StringUtils.isBlank(serial) || !serial.contains("-")) {
            return null;
        }
        return filter.replace("serial:" + serial, "serial:" + serial.replace("-", ""));
    }

    /**
     * Generate custom report for a given asset.
     *
     * @param filter   Filter the parts based on the conditions
     * @param output   Optional output type: json | html (default)
     * @param callback   The JSON callback method to be returned with the response object (optional)
     * @param headers Raw HTTP headers for the request. Typically include:
     *                - Content-Type: application/json
     *                - X-Auth-Token or X-EBAY-TF-AUTHORIZATION for authentication
     * @param request
     * @param uriInfo
     * @param skip Optional query parameter: 0
     * @param limit Optional query parameter: 1000
     * @response.representation.200.mediaType application/json
     * @return the json status object
     */
    @GET
    @Path("assetcustomreport")
    @Produces("application/json")
    public Response assetCustomReport(
        @QueryParam("filter") String filter,
        @DefaultValue("0") @QueryParam("skip") int skip, 
        @DefaultValue("1000") @QueryParam("limit") int limit,
        @QueryParam("output") String output,
        @QueryParam("callback") String callback,
        @Context HttpHeaders headers,
        @Context HttpServletRequest request,
        @Context UriInfo uriInfo)
    {
        EntityResponse r = new EntityResponse("assetcustomreport", null, uriInfo, headers, request);
        try {
            EntityResult customReport = null;
            if (StringUtils.isNotBlank(filter)) {
            	String assetid = null;
            	//String category = null;
            	Map<String, String> map = EntityResult.splitToMap(filter);
            	if (map.containsKey("assetid")) {
            		assetid = map.get("assetid");
            	}
            	/*if (map.containsKey("category")) {
            		category = map.get("category");
            	}*/

            	// fetch asset details from CMS
            	String rack = StateServer.getInstance().getRack(assetid, SOURCE.DEFAULT);
            	EntityResult result = StateServer.getInstance().asset(rack, assetid, StateServer.SOURCE.DEFAULT);
            	Entity asset = result.getSingle();
            	String manufacturer = asset.get(StateConstants.MANUFACTURER);

            	int yrs = PaasContext.getIntProperty("ih4ws." + manufacturer.toLowerCase() + ".oow.criteria", -3);
            	String createTimeStr = StateServer.getInstance().getAssetCreatedTime(assetid, SOURCE.DEFAULT);
            	long msec = Long.parseLong(createTimeStr);
            	Date temp = new Date(msec);

            	SimpleDateFormat formatter = new SimpleDateFormat("yyyy-MM-dd HH:mm:ss");
            	String actual = formatter.format(temp);
            	Date actualDate = formatter.parse(actual);

            	Calendar nowDate = Calendar.getInstance();
            	nowDate.add(Calendar.YEAR, yrs);
            	Date d = nowDate.getTime();
            	String wlimit = formatter.format(d);
            	Date todate = formatter.parse(wlimit);

            	boolean oow = false;
            	HashSet<String> criteria = PaasContext.getSetProperty("ih4ws." + manufacturer.toLowerCase() + ".iw.part.allocation");
            	if (actualDate.before(todate)) {
            		oow = true;
            		criteria = PaasContext.getSetProperty("ih4ws." + manufacturer.toLowerCase() + ".oow.part.allocation");
            	}

            	List<Entity> eList = InventoryManagementDao.assetCustomReport(criteria, filter);
            	int total = eList.size();
            	if (limit > total) {
            		limit = total;
            	}
            	List<Entity> fList = eList.subList(skip, limit);
            	customReport = new EntityResult(fList);
            	filter = filter.replaceAll(",", " && ");

            	Entity e = new Entity("metrics", null, null);
            	e.set("filter", filter);
            	e.set("assetid", assetid);
            	e.set("total", Integer.toString(total));
            	e.set("skip", Integer.toString(skip));
            	e.set("limit", Integer.toString(limit));

            	customReport.setMetadata(e);
            	r.setResult(customReport);
            	r.getStatus().setStatusCode(PaasStatus.OK);
            	r.getStatus().setMessage(filter);
            } else {
            	r.setResult(new EntityResult());
            	r.getStatus().setStatusCode(PaasStatus.OK);
            	r.getStatus().setMessage("no-filter");
            }          
        } catch (Exception e) {
            LOG.ERROR(this, e, "Custom inventory report for asset failure: " + uriInfo.getPath());
            return r.finish(output, callback, "/dashboard/inventorymanagement/assetcustomreport.jsp", e);
        }

        return r.finish(output, callback, "/dashboard/inventorymanagement/assetcustomreport.jsp");
    }
    
    /**
     * Generate wiri report.
     *
     * @param output   Optional output type: json | html (default)
     * @param callback   The JSON callback method to be returned with the response object (optional)
     * @param headers Raw HTTP headers for the request. Typically include:
     *                - Content-Type: application/json
     *                - X-Auth-Token or X-EBAY-TF-AUTHORIZATION for authentication
     * @param request
     * @param uriInfo
     * @param region Optional query parameter: region
     * @response.representation.200.mediaType application/json
     * @return the json status object
     */
    @GET
    @Path("wirireport")
    @Produces("application/json")
    public Response wiriReport(
        @QueryParam("region") String region,
        @QueryParam("output") String output,
        @QueryParam("callback") String callback,
        @Context HttpHeaders headers,
        @Context HttpServletRequest request,
        @Context UriInfo uriInfo)
    {
        EntityResponse r = new EntityResponse("wirireport", null, uriInfo, headers, request);
        try {
            List<Entity> report = null;
            if (StringUtils.isNotBlank(region)) {
            		report = InventoryManagementDao.getPartThresholds(region);
            		r.getStatus().setMessage(region);
            } else {
            		report = InventoryManagementDao.getPartThresholds(null);
            		r.getStatus().setMessage("no-filter");
            }
            r.setResult(new EntityResult(report));
            r.getStatus().setStatusCode(PaasStatus.OK);
                     
        } catch (Exception e) {
            LOG.ERROR(this, e, "Wiri report failure: " + uriInfo.getPath());
            return r.finish(output, callback, "/dashboard/inventorymanagement/viewthresholds.jsp", e);
        }

        return r.finish(output, callback, "/dashboard/inventorymanagement/viewthresholds.jsp");
    }
    
    /**
	 * Bulk Delete Parts.
	 *
	 * @param parts Serial numbers of the parts to be deleted
	 * @param output Optional output type: json | html (default)
	 * @param callback The JSON callback method to be returned with the response object (optional)
	 * @param headers Raw HTTP headers for the request. Typically include:
	 *                - Content-Type: application/json
	 *                - X-Auth-Token or X-EBAY-TF-AUTHORIZATION for authentication
	 * @param request
	 * @param uriInfo
	 * Form parameter: sns
	 * @response.representation.200.mediaType application/json
	 * @return the json status object
	 */
	@POST
	@Path("bulkdelete")
	@Produces("application/json")
	public Response bulkDeleteParts(
			@FormParam("sns") String parts,
			@QueryParam("output") String output,
			@QueryParam("callback") String callback,
			@Context HttpHeaders headers,
			@Context HttpServletRequest request,
			@Context UriInfo uriInfo) {

		EntityResponse r = new EntityResponse("bulkDeleteParts", parts, uriInfo, headers, request);
		Entity details = new Entity(Entity.INVENTORY_SERVICE, "bulkDeleteParts", parts);
		String user = r.getUser();
		LOG.INFO(this, "Bulk delete parts [" + parts + "] triggered by: " +  user);
		String msg = null;
		try {
			for (String sn : parts.split("[\\s,]+")) {
				InventoryManagementDao.deletePart(sn);
			}

			msg = "Deleted parts successfully";
			r.setResult(new EntityResult(details));
			r.setStatusMessage(PaasStatus.OK, msg);
		} catch (Exception e) {
			LOG.ERROR(this, e, "Parts deletion failed: "+ parts + ". " + uriInfo.getPath());
			msg = "Parts deletion failed";
			r.setResult(new EntityResult(details));
			r.setStatusMessage(PaasStatus.ERROR, msg);
			return r.finish(output, callback, "/dashboard/inventorymanagement/bulkdeleteparts.jsp", e);
		}

		return r.finish(output, callback, "/dashboard/inventorymanagement/bulkdeleteparts.jsp");
	}
	
	/**
	 * Bulk Update Parts.
	 *
	 * @param parts Serial numbers of the parts to be updated
	 * @param output Optional output type: json | html (default)
	 * @param callback The JSON callback method to be returned with the response object (optional)
	 * @param headers Raw HTTP headers for the request. Typically include:
	 *                - Content-Type: application/json
	 *                - X-Auth-Token or X-EBAY-TF-AUTHORIZATION for authentication
	 * @param request
	 * @param uriInfo
	 * Form parameter: sns
	 * @param location Form parameter: location
	 * @param dcSite Form parameter: dcsite
	 * @param lockerCage Form parameter: lockercage
	 * @param rackShelf Form parameter: rackshelf
	 * @param invType Form parameter: itype
	 * @param category Form parameter: category
	 * @param description Form parameter: description
	 * @param orderNumber Form parameter: ordernumber
	 * @param vendor Form parameter: vendor
	 * @param manufacturer Form parameter: manufacturer
	 * @param vendorPartNumber Form parameter: vendorpn
	 * @param manufacturerPartNumber Form parameter: manufacturerpn
	 * @param partFru Form parameter: partfru
	 * @param ticket Form parameter: ticket
	 * @param asset Form parameter: asset
	 * @param installedBy Form parameter: installedby
	 * @param subtype1 Form parameter: subtype1
	 * @param subtype2 Form parameter: subtype2
	 * @param subtype3 Form parameter: subtype3
	 * @param subtype4 Form parameter: subtype4
	 * @param subtype5 Form parameter: subtype5
	 * @param subtype6 Form parameter: subtype6
	 * @param subtype7 Form parameter: subtype7
	 * @param subtype8 Form parameter: subtype8
	 * @param subtype9 Form parameter: subtype9
	 * @param subtype10 Form parameter: subtype10
	 * @param subtype11 Form parameter: subtype11
	 * @param subtype12 Form parameter: subtype12
	 * @param subtype13 Form parameter: subtype13
	 * @param subtype14 Form parameter: subtype14
	 * @param subtype15 Form parameter: subtype15
	 * @param subtype16 Form parameter: subtype16
	 * @param subtype17 Form parameter: subtype17
	 * @param subtype18 Form parameter: subtype18
	 * @param subtype19 Form parameter: subtype19
	 * @param subtype20 Form parameter: subtype20
	 * @response.representation.200.mediaType application/json
	 * @return the json status object
	 */
	@POST
	@Path("bulkupdate")
	@Produces("application/json")
	public Response bulkUpdateParts(
			@FormParam("sns") String parts,
			@FormParam("location") String location,
			@FormParam("dcsite") String dcSite,
			@FormParam("lockercage") String lockerCage,
			@FormParam("rackshelf") String rackShelf,
			@FormParam("itype") String invType,
			@FormParam("category") String category,
			@FormParam("description") String description,
			@FormParam("ordernumber") String orderNumber,
			@FormParam("vendor") String vendor,
			@FormParam("manufacturer") String manufacturer,
			@FormParam("vendorpn") String vendorPartNumber,
			@FormParam("manufacturerpn") String manufacturerPartNumber,
			@FormParam("partfru") String partFru,
			@FormParam("ticket") String ticket,
			@FormParam("asset") String asset,
			@FormParam("installedby") String installedBy,
			@FormParam("subtype1") String subtype1,
			@FormParam("subtype2") String subtype2,
			@FormParam("subtype3") String subtype3,
			@FormParam("subtype4") String subtype4,
			@FormParam("subtype5") String subtype5,
			@FormParam("subtype6") String subtype6,
			@FormParam("subtype7") String subtype7,
			@FormParam("subtype8") String subtype8,
			@FormParam("subtype9") String subtype9,
			@FormParam("subtype10") String subtype10,
			@FormParam("subtype11") String subtype11,
			@FormParam("subtype12") String subtype12,
			@FormParam("subtype13") String subtype13,
			@FormParam("subtype14") String subtype14,
			@FormParam("subtype15") String subtype15,
			@FormParam("subtype16") String subtype16,
			@FormParam("subtype17") String subtype17,
			@FormParam("subtype18") String subtype18,
			@FormParam("subtype19") String subtype19,
			@FormParam("subtype20") String subtype20,
			@QueryParam("output") String output,
			@QueryParam("callback") String callback,
			@Context HttpHeaders headers, 
			@Context HttpServletRequest request,
			@Context UriInfo uriInfo) {

		EntityResponse r = new EntityResponse("bulkUpdateParts", parts, uriInfo, headers, request);
		Entity details = new Entity(Entity.INVENTORY_SERVICE, "bulkUpdateParts", parts);
		String user = r.getUser();
		LOG.INFO(this, "Bulk update parts [" + parts + "] triggered by: " +  user);
		String msg = null;
		try {
			String inventorySubtype = "";
			if (StringUtils.isNotBlank(subtype1)) {
				inventorySubtype += subtype1 + "; ";
			}
			if (StringUtils.isNotBlank(subtype2)) {
				inventorySubtype += subtype2 + "; ";
			}
			if (StringUtils.isNotBlank(subtype3)) {
				inventorySubtype += subtype3 + "; ";
			}
			if (StringUtils.isNotBlank(subtype4)) {
				inventorySubtype += subtype4 + "; ";
			}
			if (StringUtils.isNotBlank(subtype5)) {
				inventorySubtype += subtype5 + "; ";
			}
			if (StringUtils.isNotBlank(subtype6)) {
				inventorySubtype += subtype6 + "; ";
			}
			if (StringUtils.isNotBlank(subtype7)) {
				inventorySubtype += subtype7 + "; ";
			}
			if (StringUtils.isNotBlank(subtype8)) {
				inventorySubtype += subtype8 + "; ";
			}
			if (StringUtils.isNotBlank(subtype9)) {
				inventorySubtype += subtype9 + "; ";
			}
			if (StringUtils.isNotBlank(subtype10)) {
				inventorySubtype += subtype10 + "; ";
			}
			if (StringUtils.isNotBlank(subtype11)) {
				inventorySubtype += subtype11 + "; ";
			}
			if (StringUtils.isNotBlank(subtype12)) {
				inventorySubtype += subtype12 + "; ";
			}
			if (StringUtils.isNotBlank(subtype13)) {
				inventorySubtype += subtype13 + "; ";
			}
			if (StringUtils.isNotBlank(subtype14)) {
				inventorySubtype += subtype14 + "; ";
			}
			if (StringUtils.isNotBlank(subtype15)) {
				inventorySubtype += subtype15 + "; ";
			}
			if (StringUtils.isNotBlank(subtype16)) {
				inventorySubtype += subtype16 + "; ";
			}
			if (StringUtils.isNotBlank(subtype17)) {
				inventorySubtype += subtype17 + "; ";
			}
			if (StringUtils.isNotBlank(subtype18)) {
				inventorySubtype += subtype18 + "; ";
			}
			if (StringUtils.isNotBlank(subtype19)) {
				inventorySubtype += subtype19 + "; ";
			}
			if (StringUtils.isNotBlank(subtype20)) {
				inventorySubtype += subtype20 + "; ";
			}
			if (StringUtils.isNotBlank(inventorySubtype)) {
				inventorySubtype = inventorySubtype.substring(0, inventorySubtype.length()-2);
			}
			
			HashSet<String> updatedMappings = new HashSet<String>();
			for (String sn : parts.split("[\\s,]+")) {
				InventoryManagementDao.partCheckinUpdate(manufacturerPartNumber, sn, null, category, null, manufacturer,
						description, null, location, user, null, null, orderNumber, dcSite, 
						lockerCage, rackShelf, null, null, invType, inventorySubtype);
				String effectivePartNumber = StringUtils.isNotBlank(manufacturerPartNumber)
						? manufacturerPartNumber : InventoryManagementDao.getPartNumber(sn);
				if ((StringUtils.isNotBlank(vendor) || StringUtils.isNotBlank(vendorPartNumber)
						|| StringUtils.isNotBlank(partFru)) && StringUtils.isNotBlank(effectivePartNumber)
						&& updatedMappings.add(effectivePartNumber)) {
					if (InventoryManagementDao.vendorMappingExistsInDB(effectivePartNumber)) {
						InventoryManagementDao.mapVendorManufacturerUpdate(vendor, vendorPartNumber, null, null,
								effectivePartNumber, user, partFru, null);
					} else {
						InventoryManagementDao.mapVendorManufacturerInsert(vendor, vendorPartNumber, null, manufacturer,
								effectivePartNumber, user, partFru, null);
					}
				}
				InventoryManagementDao.updateInstalledPartHistory(sn, user, asset, ticket, installedBy);
			}

			msg = "Updated parts successfully";
			r.setResult(new EntityResult(details));
			r.setStatusMessage(PaasStatus.OK, msg);
		} catch (Exception e) {
			LOG.ERROR(this, e, "Parts updation failed: "+ parts + ". " + uriInfo.getPath());
			msg = "Parts updation failed";
			r.setResult(new EntityResult(details));
			r.setStatusMessage(PaasStatus.ERROR, msg);
			return r.finish(output, callback, "/dashboard/inventorymanagement/bulkupdateparts.jsp", e);
		}

		return r.finish(output, callback, "/dashboard/inventorymanagement/bulkupdateparts.jsp");
	}
	
	/**
	 * Clear Installed Info & Make Parts Available.
	 *
	 * @param parts Serial numbers of the parts to be cleared
	 * @param output Optional output type: json | html (default)
	 * @param callback The JSON callback method to be returned with the response object (optional)
	 * @param headers Raw HTTP headers for the request. Typically include:
	 *                - Content-Type: application/json
	 *                - X-Auth-Token or X-EBAY-TF-AUTHORIZATION for authentication
	 * @param request
	 * @param uriInfo
	 * Form parameter: sns
	 * @response.representation.200.mediaType application/json
	 * @return the json status object
	 */
	@POST
	@Path("clearinstalledinfo")
	@Produces("application/json")
	public Response clearInstalledInfo(
			@FormParam("sns") String parts,
			@QueryParam("output") String output,
			@QueryParam("callback") String callback,
			@Context HttpHeaders headers, 
			@Context HttpServletRequest request,
			@Context UriInfo uriInfo) {

		EntityResponse r = new EntityResponse("clearInstalledInfo", parts, uriInfo, headers, request);
		Entity details = new Entity(Entity.INVENTORY_SERVICE, "clearInstalledInfo", parts);
		String user = r.getUser();
		LOG.INFO(this, "Clear installed info for parts [" + parts + "] triggered by: " +  user);
		String msg = null;
		try {
			for (String sn : parts.split("[\\s,]+")) {
				InventoryManagementDao.clearInstalledRecord(sn);
				InventoryManagementDao.updatePartStatus(sn, "available");
			}		
			msg = "Cleared installed info and made parts available.";
			r.setResult(new EntityResult(details));
			r.setStatusMessage(PaasStatus.OK, msg);
		} catch (Exception e) {
			LOG.ERROR(this, e, "Failed to clear installed info: "+ parts + ". " + uriInfo.getPath());
			msg = "Failed to clear installed info.";
			r.setResult(new EntityResult(details));
			r.setStatusMessage(PaasStatus.ERROR, msg);
			return r.finish(output, callback, "/dashboard/inventorymanagement/clearinstalledinfo.jsp", e);
		}

		return r.finish(output, callback, "/dashboard/inventorymanagement/clearinstalledinfo.jsp");
	}
	
//	/**
//	 * Clear the inventory DB.
//	 *
//	 * @param output Optional output type: json | html (default)
//	 * @param callback The JSON callback method to be returned with the response object (optional)
//	 * @param headers
//	 * @param request
//	 * @param uriInfo
//	 * @response.representation.200.mediaType application/json
//	 * @return the json status object
//	 */
//	@POST
//	@Path("disabledcleardb")
//	@Produces("application/json")
//	public Response clearDB(
//			@QueryParam("output") String output,
//			@QueryParam("callback") String callback,
//			@Context HttpHeaders headers,
//			@Context HttpServletRequest request,
//			@Context UriInfo uriInfo) {
//
//		EntityResponse r = new EntityResponse("clearDB", "clearDB", uriInfo, headers, request);
//		Entity details = new Entity(Entity.INVENTORY_SERVICE, "clearDB", "clearDB");
//		String user = r.getUser();
//		LOG.INFO(this, "Clear inventory DB action triggered by: " +  user);
//		String msg = null;
//		try {
//			InventoryManagementDao.clearPartsTable();
//			InventoryManagementDao.clearInstalledPartsTable();
//			InventoryManagementDao.clearVendorManufacturerMappingTable();
//			InventoryManagementDao.clearPartSkuMappingTable();
//
//			msg = "Cleared the inventory DB";
//			r.setResult(new EntityResult(details));
//			r.setStatusMessage(PaasStatus.OK, msg);
//		} catch (Exception e) {
//			LOG.ERROR(this, e, "Inventory data deletion failed. " + uriInfo.getPath());
//			msg = "Inventory data deletion failed";
//			r.setResult(new EntityResult(details));
//			r.setStatusMessage(PaasStatus.ERROR, msg);
//			return r.finish(output, callback, "/dashboard/inventorymanagement/result.jsp", e);
//		}
//
//		return r.finish(output, callback, "/dashboard/inventorymanagement/result.jsp");
//	}
	
	
	/**
	 * Update alert setting with action
	 *
	 * @param partNumber Path parameter: partnumber
	 * @param region Path parameter: region
	 * @param action Path parameter: action
	 * @param output Optional output type: json | html (default)
	 * @param callback The JSON callback method to be returned with the response object (optional)
	 * @param headers Raw HTTP headers for the request. Typically include:
	 *                - Content-Type: application/json
	 *                - X-Auth-Token or X-EBAY-TF-AUTHORIZATION for authentication
	 * @param request The HTTP servlet request
	 * @param uriInfo URI information for the request
	 * @response.representation.200.mediaType application/json
	 * @return the json status object
	 */
	/*
	@GET
	@Path("updatealertsetting/{partnumber}/{region}/{action}")
	@Produces("application/json")
	public Response updateAlertSetting(
			@PathParam("partnumber") final String partNumber,
            @PathParam("region") final String region,
            @PathParam("action") final String action,
            @QueryParam("output") String output,
			@QueryParam("callback") String callback,
			@Context HttpHeaders headers, 
			@Context HttpServletRequest request,
			@Context UriInfo uriInfo) {

		EntityResponse r = new EntityResponse("updateAlertSetting", "updateAlertSetting", uriInfo, headers, request);
		Entity details = new Entity(Entity.INVENTORY_SERVICE, "updateAlertSetting", partNumber);
		details.set("region", region);
		details.set("action", action);
		String user = r.getUser();
		LOG.INFO(this, "Alert setting update triggered by: " +  user);
		String msg = null;
		
		try {
			String status = null;
			if (StringUtils.equalsIgnoreCase(action, "disable")) {
				status = "disabled";
			} else {
				status = "enabled";
			}
			InventoryManagementDao.updateStockAlertTable(partNumber, region, null, null, null, null, null, status, reason, user);	
			msg = "Updated the alert setting for " + partNumber + " in " + region;		
			r.setResult(new EntityResult(details));
			r.setStatusMessage(PaasStatus.OK, msg);
		} catch (Exception e) {
			LOG.ERROR(this, e, "Alert setting update failed. " + uriInfo.getPath());
			msg = "Alert setting update failed.";
			r.setResult(new EntityResult(details));
			r.setStatusMessage(PaasStatus.ERROR, msg);
			return r.finish(output, callback, "/dashboard/inventorymanagement/result.jsp", e);
		}

		return r.finish(output, callback, "/dashboard/inventorymanagement/result.jsp");
	}
	*/
	
	/**
	 * Process Alert Data.
	 *
	 * @param output Optional output type: json | html (default)
	 * @param callback The JSON callback method to be returned with the response object (optional)
	 * @param headers Raw HTTP headers for the request. Typically include:
	 *                - Content-Type: application/json
	 *                - X-Auth-Token or X-EBAY-TF-AUTHORIZATION for authentication
	 * @param request
	 * @param uriInfo
	 * @param partNumber Path parameter: partnumber
	 * @param region Path parameter: region
	 * @response.representation.200.mediaType application/json
	 * @return the json status object
	 */
	@GET
	@Path("processalertdata/{partnumber}/{region}")
	@Produces("application/json")
	public Response processAlertData(
			@PathParam("partnumber") final String partNumber,
			@PathParam("region") final String region,
			@QueryParam("output") String output,
			@QueryParam("callback") String callback,
			@Context HttpHeaders headers,
			@Context HttpServletRequest request,
			@Context UriInfo uriInfo) {

		EntityResponse r = new EntityResponse("processAlertData", "processAlertData", uriInfo, headers, request);
		Entity details = new Entity(Entity.INVENTORY_SERVICE, "processAlertData", partNumber);
		String user = r.getUser();
		LOG.INFO(this, "Process alert data triggered by: " +  user);
		Entity part = null;
		try {
			if (!StringUtils.equalsIgnoreCase(partNumber, "new") && !StringUtils.equalsIgnoreCase(region, "new")) {
				part = InventoryManagementDao.getPartAlertData(partNumber, region);
			}
			EntityResult res = new EntityResult(details);
			res.setMetadata(part);
			r.setResult(res);
			r.setStatusMessage(PaasStatus.OK, "");
		} catch (Exception e) {
			LOG.ERROR(this, e, "Alert data processing failed. " + uriInfo.getPath());
			EntityResult res = new EntityResult(details);
			res.setMetadata(part);
			r.setResult(res);
			r.setStatusMessage(PaasStatus.ERROR, "");
			return r.finish(output, callback, "/dashboard/inventorymanagement/inventoryalert.jsp", e);
		}

		return r.finish(output, callback, "/dashboard/inventorymanagement/inventoryalert.jsp");
	}
    
}

