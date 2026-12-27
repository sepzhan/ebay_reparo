package com.ebay.cloud.reparo.inventorymanagement;

import com.ebay.cloud.reparo.api.data.Entity;
import com.ebay.cloud.reparo.api.data.EntityResult;
import com.ebay.cloud.reparo.auth.LoginUtil;
import com.ebay.cloud.reparo.stateserver.StateConstants;
import com.ebay.cloud.reparo.stateserver.StateServer;
import com.ebay.cloud.reparo.stateserver.StateServer.SOURCE;
import com.ebay.cloud.reparo.util.LOG;
import org.apache.commons.lang.StringUtils;
import javax.servlet.ServletException;
import javax.servlet.annotation.MultipartConfig;
import javax.servlet.http.HttpServlet;
import javax.servlet.http.HttpServletRequest;
import javax.servlet.http.HttpServletResponse;
import javax.servlet.http.Part;
import java.io.*;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;

@MultipartConfig
public class UploadInventorySheet extends HttpServlet {

	@Override
	public void doPost(HttpServletRequest request, HttpServletResponse response) throws ServletException, IOException {

		try {
			PrintWriter out = response.getWriter();
			String user = (String) request.getAttribute(LoginUtil.AUTH_COOKIE_NAME);
			String type = request.getParameter("ptype");
			LOG.INFO(this, "Upload inventory sheet of type: " + type + " triggered by: " +  user);
			InputStream inputStream = null;
			Part filePart = request.getPart("file");
			if (StringUtils.equalsIgnoreCase(type, "-1")) {
				LOG.INFO(this, "Attempted to upload without choosing the file type.");
				out.println("BAD REQUEST: Attempted to upload without choosing the file type.");
				response.setStatus(HttpServletResponse.SC_BAD_REQUEST);
				return;
			}
			if (filePart == null) {
				LOG.INFO(this, "Attempted to upload without choosing a file.");
				out.println("BAD REQUEST: Attempted to upload without choosing a file.");
				response.setStatus(HttpServletResponse.SC_BAD_REQUEST);
				return;
			}
			if (filePart != null) {
				String fileName = filePart.getName();
				long fileSize = filePart.getSize();
				String fileType = filePart.getContentType();
				LOG.INFO(this, "------fileName: " + fileName + ", fileSize: " + fileSize + ", fileType: " + fileType);
				if (fileSize == 0 && fileType.equalsIgnoreCase("application/octet-stream")) {
					LOG.INFO(this, "Attempted to upload without choosing a file.");
					out.println("BAD REQUEST: Attempted to upload without choosing a file.");
					response.setStatus(HttpServletResponse.SC_BAD_REQUEST);
					return;
				}
				inputStream = filePart.getInputStream();
			}
			BufferedReader lineReader = new BufferedReader(new InputStreamReader(inputStream));
			String headerLine = null;
			String lineText = null;
			headerLine = lineReader.readLine(); // skip header line
			String[] headerData = headerLine.split(",");
			LOG.INFO(this, "------Header column count: " + headerData.length);
			/*//------COLUMN NAMES-----
			//Order Number
			//Location (Region)
			//DC Site
			//Parts locker cage
			//Rack Shelf
			//Vendor
			//Manufacturer
			//Lot/Control
			//partSN
			//vendorPN
			//manufacturerPN
			//partFRU
			//partSKU
			//Part Description
			//Category
			//Ship Date
			//Track Number
			//Comments/Notes
			//Consumed (Y/N) - gives STATUS
			//SCTASK Number
			//AssetID
			//Server SKU
			//Inventory Type
			//Inventory Subtype
			//Date Installed
			//Installed By
			*/
			if (headerData.length != 26) {
				LOG.ERROR(this, "Spreadsheet header validation failed, few columns are missing. Upload aborted.");
				out.println("BAD REQUEST: Spreadsheet header validation failed, few columns are missing. Upload aborted.");
				response.setStatus(HttpServletResponse.SC_BAD_REQUEST);
				return;
			}
			String horderNumber = headerData[0].trim();
			String hlocation = headerData[1].trim();
			String hdcSite = headerData[2].trim();
			String hlockerCage = headerData[3].trim();
			String hrackShelf = headerData[4].trim();
			String hvendor = headerData[5].trim();
			String hmanufacturer = headerData[6].trim();
			String hlot = headerData[7].trim();
			String hserialNumber = headerData[8].trim();
			String hvendorPartNumber = headerData[9].trim();
			String hpartNumber = headerData[10].trim();
			String hpartFru = headerData[11].trim();
			String hpartSku = headerData[12].trim();
			String hdescription = headerData[13].trim();
			String hcategory = headerData[14].trim();
			String hshipDate = headerData[15].trim();
			String htrackingNumber = headerData[16].trim();
			String hcomments = headerData[17].trim();
			String hconsumed = headerData[18].trim();
			String hticket = headerData[19].trim();
			String hasset = headerData[20].trim();
			String hsku = headerData[21].trim();
			String hinventoryType = headerData[22].trim();
			String hinventorySubtype = headerData[23].trim();
			String hdateInstalled = headerData[24].trim();
			String hinstalledBy = headerData[25].trim();
			
			if (!(StringUtils.equalsIgnoreCase(horderNumber, "Order Number") && StringUtils.equalsIgnoreCase(hlocation, "Location (Region)") && 
					StringUtils.equalsIgnoreCase(hdcSite, "DC Site") && StringUtils.equalsIgnoreCase(hlockerCage, "Parts locker cage") && 
					StringUtils.equalsIgnoreCase(hrackShelf, "Rack Shelf") && StringUtils.equalsIgnoreCase(hvendor, "Vendor") && 
					StringUtils.equalsIgnoreCase(hmanufacturer, "Manufacturer") && StringUtils.equalsIgnoreCase(hlot, "Lot/Control") && 
					StringUtils.equalsIgnoreCase(hserialNumber, "partSN") && StringUtils.equalsIgnoreCase(hvendorPartNumber, "vendorPN") && 
					StringUtils.equalsIgnoreCase(hpartNumber, "manufacturerPN") && StringUtils.equalsIgnoreCase(hpartFru, "partFRU") && 
					StringUtils.equalsIgnoreCase(hpartSku, "partSKU") && StringUtils.equalsIgnoreCase(hdescription, "Part Description") && 
					StringUtils.equalsIgnoreCase(hcategory, "Category") && StringUtils.equalsIgnoreCase(hshipDate, "Ship Date") && 
					StringUtils.equalsIgnoreCase(htrackingNumber, "Track Number") && StringUtils.equalsIgnoreCase(hcomments, "Comments/Notes") && 
					StringUtils.equalsIgnoreCase(hconsumed, "Consumed (Y/N)") && StringUtils.equalsIgnoreCase(hticket, "SCTASK Number") && 
					StringUtils.equalsIgnoreCase(hasset, "AssetID") && StringUtils.equalsIgnoreCase(hsku, "Server SKU") && 
					StringUtils.equalsIgnoreCase(hinventoryType, "Inventory Type") && StringUtils.equalsIgnoreCase(hinventorySubtype, "Inventory Subtype") && 
					StringUtils.equalsIgnoreCase(hdateInstalled, "Date Installed") && StringUtils.equalsIgnoreCase(hinstalledBy, "Installed By"))) {
				
				LOG.ERROR(this, "Columns in the spreadsheet header are not in the expected order/format. Upload aborted.");
				out.println("BAD REQUEST: Columns in the spreadsheet header are not in the expected order/format. Upload aborted.");
				response.setStatus(HttpServletResponse.SC_BAD_REQUEST);
				return;
			}
			
			SimpleDateFormat formatter = new SimpleDateFormat("yyyy-MM-dd");			
			List<String> reusedParts = new ArrayList<String>();
			
			while ((lineText = lineReader.readLine()) != null) {
				String[] data = lineText.split(",", -1);
				
				String orderNumber = StringUtils.isNotBlank(data[0]) ? data[0].trim() : null;
				String location = StringUtils.isNotBlank(data[1]) ? data[1].trim() : null;
				String dcSite = StringUtils.isNotBlank(data[2]) ? data[2].trim() : null;
				String lockerCage = StringUtils.isNotBlank(data[3]) ? data[3].trim() : null;
				String rackShelf = StringUtils.isNotBlank(data[4]) ? data[4].trim() : null;
				String vendor = StringUtils.isNotBlank(data[5]) ? data[5].trim() : null;
				String manufacturer = StringUtils.isNotBlank(data[6]) ? data[6].trim() : null;
				String lot = StringUtils.isNotBlank(data[7]) ? data[7].trim() : null;
				String serialNumber = StringUtils.isNotBlank(data[8]) ? data[8].trim() : null;
				String vendorPartNumber = StringUtils.isNotBlank(data[9]) ? data[9].trim() : null;
				String partNumber = StringUtils.isNotBlank(data[10]) ? data[10].trim() : null;
				String partFru = StringUtils.isNotBlank(data[11]) ? data[11].trim() : null;
				String partSku = StringUtils.isNotBlank(data[12]) ? data[12].trim() : null;
				String description = StringUtils.isNotBlank(data[13]) ? data[13].trim() : null;
				String category = StringUtils.isNotBlank(data[14]) ? data[14].trim() : null;
				String shipDate = StringUtils.isNotBlank(data[15]) ? data[15].trim() : null;
				if (StringUtils.isNotBlank(shipDate)) {
					try {
						Date sdate = formatter.parse(shipDate);
					} catch (Exception pe) {
						LOG.ERROR(this, "Ship Date is not in yyyy-MM-dd format. Upload aborted.");
						out.println("BAD REQUEST: Ship Date is not in yyyy-MM-dd format. Upload aborted.");
						response.setStatus(HttpServletResponse.SC_BAD_REQUEST);
						return;
					}
				}
				String trackingNumber = StringUtils.isNotBlank(data[16]) ? data[16].trim() : null;
				String comments = StringUtils.isNotBlank(data[17]) ? data[17].trim() : null;
				String consumed = StringUtils.isNotBlank(data[18]) ? data[18].trim() : null;
				String ticket = StringUtils.isNotBlank(data[19]) ? data[19].trim() : null;
				String asset = StringUtils.isNotBlank(data[20]) ? data[20].trim() : null;
				String serverSku = StringUtils.isNotBlank(data[21]) ? data[21].trim() : null;
				String inventoryType = StringUtils.isNotBlank(data[22]) ? data[22].trim() : null;
				String inventorySubtype = StringUtils.isNotBlank(data[23]) ? data[23].trim() : null;
				String dateInstalled = StringUtils.isNotBlank(data[24]) ? data[24].trim() : null;
				if (StringUtils.isNotBlank(dateInstalled)) {
					try {
						Date idate = formatter.parse(dateInstalled);
					} catch (Exception pe) {
						LOG.ERROR(this, "Date Installed is not in yyyy-MM-dd format. Upload aborted.");
						out.println("BAD REQUEST: Date Installed is not in yyyy-MM-dd format. Upload aborted.");
						response.setStatus(HttpServletResponse.SC_BAD_REQUEST);
						return;
					}
				}
				String installedBy = StringUtils.isNotBlank(data[25]) ? data[25].trim() : user;
				String status = null;
				
				if (StringUtils.equalsIgnoreCase(type, "shipment")) {
					status = "pending";
				} else if (StringUtils.equalsIgnoreCase(type, "received")) {
					if (StringUtils.equalsIgnoreCase(consumed, "Y")) {
						status = "installed";
					} else {
						status = "available";
					}
				}
				//check if entry already exists in parts table, add/update accordingly
				if (!InventoryManagementDao.partExistsInDB(serialNumber)) {
					InventoryManagementDao.partCheckinInsert(partNumber, serialNumber, lot, category, null, manufacturer, description, status, location, user, null, comments, orderNumber, dcSite, lockerCage, rackShelf, shipDate, trackingNumber, inventoryType, inventorySubtype);
				} else {
					if (!InventoryManagementDao.installedInDB(serialNumber)) {
						//don't override available record as pending
						if (StringUtils.equalsIgnoreCase(status, "pending")) {
							String oldStatus = InventoryManagementDao.getPartStatus(serialNumber);
							if (StringUtils.equalsIgnoreCase(oldStatus, "available")) {
								status = oldStatus;
							}
						}
						InventoryManagementDao.partCheckinUpdate(partNumber, serialNumber, lot, category, null, manufacturer, description, status, location, user, null, comments, orderNumber, dcSite, lockerCage, rackShelf, shipDate, trackingNumber, inventoryType, inventorySubtype);
					} else {
						//Archive existing installed record and make the part available for re-use
						InventoryManagementDao.archiveInstalledRecord(serialNumber);
						InventoryManagementDao.updatePartStatus(serialNumber, "available");
						reusedParts.add(serialNumber);
					}
				}
				
				if (StringUtils.isNotBlank(partNumber)) {
					//check if entry already exists in vendor-manufacturer mapping table, add/update accordingly
					if (!InventoryManagementDao.vendorMappingExistsInDB(partNumber)) {
						InventoryManagementDao.mapVendorManufacturerInsert(vendor, vendorPartNumber, null, manufacturer, partNumber, user, partFru, partSku);
					} else {
						InventoryManagementDao.mapVendorManufacturerUpdate(vendor, vendorPartNumber, null, manufacturer, partNumber, user, partFru, partSku);
					}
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
				
				if (StringUtils.equalsIgnoreCase(status, "installed")) {
					String sku = null;
					Entity esku = StateServer.getInstance().skuOnAsset(asset, StateServer.SOURCE.DEFAULT);
					if (esku != null) {
						sku = esku.getName();
					}
					//MODIFY checkout based on serial number as partid is being created at the same time
					if (!InventoryManagementDao.installedInDB(serialNumber)) {
						//fetch asset details from CMS
						String sn = null;
						String model = null;
						String amanufacturer = null;
						String rlocation = null;
						String rack = StateServer.getInstance().getRack(asset, SOURCE.DEFAULT);
						EntityResult result = StateServer.getInstance().asset(rack, asset, StateServer.SOURCE.DEFAULT);
						Entity easset = result.getSingle();
						sn = easset.get(StateConstants.SERIAL);
						model = easset.get(StateConstants.MODEL);
						amanufacturer = easset.get(StateConstants.MANUFACTURER);
						rlocation = easset.get(StateConstants.LOCATIONCODE);
						
						InventoryManagementDao.updateInstalledParts(serialNumber, dateInstalled, installedBy, user, asset, 
								sn, model, amanufacturer, rlocation, sku, ticket);
					} else {
						LOG.INFO(this, "Part is already installed, SN: " + serialNumber);
					}
				}
			}
			String addMsg = "";
			if (reusedParts.size() > 0) {
				addMsg = reusedParts.size() + " parts are made available to reuse.";
			}
			LOG.INFO(this, "Uploaded inventory sheet successfully.");
			out.println("Uploaded inventory sheet successfully. " + addMsg);
			response.setStatus(HttpServletResponse.SC_OK);
		} catch (Exception e) {
			PrintWriter out = response.getWriter();
			LOG.INFO(this, e, "Failed to upload inventory sheet.");
			out.println("BAD REQUEST: Exception occurred while uploading the inventory sheet.");
			response.setStatus(HttpServletResponse.SC_BAD_REQUEST);
		}

	}
}