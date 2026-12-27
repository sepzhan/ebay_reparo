package com.ebay.cloud.reparo.nova.phantom;

import java.util.ArrayList;
import java.util.List;

import com.ebay.cloud.reparo.api.data.Entity;

public class AggregateData {
	private String az;
	private List<CellData> cells;

	public String getAz() {
		return az;
	}

	public void setAz(String az) {
		this.az = az;
	}

	public List<CellData> getCells() {
		return cells;
	}

	public void setCells(List<CellData> cells) {
		this.cells = cells;
	}

	private static List<String> getAllHosts(AggregateData aggregateData) {
		List<String> hosts = new ArrayList<>();
		if (aggregateData != null && aggregateData.getCells() != null && !aggregateData.getCells().isEmpty()) {
			for (CellData cellData : aggregateData.getCells()) {
				if (cellData.getHosts() != null && !cellData.getHosts().isEmpty()) {
					hosts.addAll(cellData.getHosts());
				}
			}
		}
		return hosts;
	}

	public static List<String> getAllHosts(List<AggregateData> aggregateDataList) {
		List<String> hosts = new ArrayList<>();
		if (aggregateDataList != null && !aggregateDataList.isEmpty()) {
			for (AggregateData aggregateData : aggregateDataList) {
				hosts.addAll(getAllHosts(aggregateData));
			}
		}
		return hosts;
	}

	private static List<Entity> toEntities(AggregateData aggregateData) {
		List<Entity> entities = new ArrayList<>();
		if (aggregateData != null && aggregateData.getCells() != null && !aggregateData.getCells().isEmpty()) {
			for (CellData cellData : aggregateData.getCells()) {
				if (cellData.getHosts() != null && !cellData.getHosts().isEmpty()) {
					// cellData.getHosts()
					for (String host : cellData.getHosts()) {
						Entity entity = new Entity("HypervisorWithAggregate", "HypervisorsWithAggregate", host);
						entity.set("az", aggregateData.getAz());
						entity.set("cell", cellData.getCell());
						entity.set("fqdn", host);
						entities.add(entity);
					}
				}
			}
		}
		return entities;
	}

	public static List<Entity> toEntities(List<AggregateData> aggregateDataList) {
		List<Entity> entities = new ArrayList<>();
		if (aggregateDataList != null && !aggregateDataList.isEmpty()) {
			for (AggregateData aggregateData : aggregateDataList) {
				entities.addAll(toEntities(aggregateData));
			}
		}
		return entities;
	}

	public static class CellData {
		private String cell;
		private List<String> hosts;

		public String getCell() {
			return cell;
		}

		public void setCell(String cell) {
			this.cell = cell;
		}

		public List<String> getHosts() {
			return hosts;
		}

		public void setHosts(List<String> hosts) {
			this.hosts = hosts;
		}
	}
}
