package com.ebay.cloud.reparo.workflow.tasks;

import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.apache.commons.lang3.StringUtils;
import org.reflections.Reflections;
import org.reflections.scanners.SubTypesScanner;
import org.reflections.util.ClasspathHelper;

import com.ebay.cloud.reparo.util.LOG;
import com.ebay.cloud.reparo.workflow.entity.WorkerTaskEntity;
import com.ebay.cloud.reparo.workflow.entity.WorkerTaskInputEntity;

public class TaskRepositoryService {
	private Map<String, String> taskClassNames;
	private Map<String, WorkerTaskEntity> workerTaskDescriptions;

	TaskRepositoryService() {
		initialize();
	}

	public void initialize() {
		taskClassNames = new HashMap<>();
		workerTaskDescriptions = new HashMap<>();
		try {
			Reflections reflections = new Reflections(
					ClasspathHelper.forPackage("com.ebay.cloud.reparo.workflow.tasks"), new SubTypesScanner());
			Set<Class<? extends BaseTask>> workerTasks = reflections.getSubTypesOf(BaseTask.class);
			if (workerTasks != null) {
				for (Class<? extends BaseTask> workerTask : workerTasks) {
					if (Modifier.isAbstract(workerTask.getModifiers())) {
						continue;
					}
					workerTaskDescriptions.put(workerTask.getSimpleName(), describe(workerTask));
					taskClassNames.put(workerTask.getSimpleName(), workerTask.getName());
				}
			} else {
				LOG.ERROR(this, "No BaseWorkerTask found to load for job self-documentation.");
			}
		} catch (Exception e) {
			LOG.ERROR(this, e, "Failure loading BaseWorkerTask for worker task documentation.");
		}
	}

	private static class Instance {
		private static final TaskRepositoryService INSTANCE = new TaskRepositoryService();
	}

	public static TaskRepositoryService instance() {
		return Instance.INSTANCE;
	}

	public boolean registerTask(Class<? extends Schedulable> claz) {
		if (taskClassNames.containsKey(claz.getSimpleName())) {
			return false;
		}
		taskClassNames.put(claz.getSimpleName(), claz.getName());
		return true;
	}

	public String resolveTaskClassName(String taskName) {
		taskName = resolveTaskName(taskName);

		if (!taskClassNames.containsKey(taskName)) {
			try {
				String className = this.getClass().getPackage().getName() + "." + taskName;
				if (StringUtils.isBlank(className)) {
					throw new IllegalArgumentException("Missing task class name");
				}

				@SuppressWarnings("unchecked")
				Class<? extends Schedulable> claz = (Class<? extends Schedulable>) Class.forName(className);
				registerTask(claz);
			} catch (Exception e) {
			}
		}
		return taskClassNames.get(taskName);
	}

	public static String resolveTaskName(String taskName) {
		return StringUtils.trim(StringUtils.split(taskName, "-_0123456789")[0]);
	}

	public Schedulable resolveTaskInstance(String className) throws Exception {
		Schedulable task = null;
		try {
			if (StringUtils.isBlank(className)) {
				throw new IllegalArgumentException("Missing task class name");
			}

			@SuppressWarnings("unchecked")
			Class<? extends Schedulable> claz = (Class<? extends Schedulable>) Class.forName(className);
			task = claz.newInstance();
		} catch (Exception e) {
			throw e;
		}
		return task;
	}

	public Map<String, WorkerTaskEntity> getDescribeMap() {
		return workerTaskDescriptions;
	}

	private WorkerTaskEntity describe(Class<? extends BaseTask> claz) throws Exception {
		WorkerTaskEntity workerTaskEntity = new WorkerTaskEntity();
		workerTaskEntity.setName(claz.getSimpleName());
		workerTaskEntity.setExecutionEngineId("reparo");

		// result.addProperty("handler", claz.getName());
		if (claz.isAnnotationPresent(TaskDescription.class)) {
			TaskDescription taskDescription = claz.getAnnotation(TaskDescription.class);
			workerTaskEntity.setDescription(taskDescription.description());
			workerTaskEntity.setOutputExample(taskDescription.outputExample());
			workerTaskEntity.setMockable(taskDescription.mockable());
		}
		workerTaskEntity.setTaskInputs(describeWorkerTaskInputs(claz));
		return workerTaskEntity;
	}

	private List<WorkerTaskInputEntity> describeWorkerTaskInputs(Class<? extends BaseTask> claz) throws Exception {
		final List<WorkerTaskInputEntity> workerTaskInputEntities = new ArrayList<>();

		visitWorkerTaskInputs(claz, new TaskRepositoryService.ICallback() {
			@Override
			public void visit(Field field) {
				WorkerTaskInputEntity workerTaskInputEntity = new WorkerTaskInputEntity();
				TaskInput taskInput = field.getAnnotation(TaskInput.class);
				if (StringUtils.isNotBlank(taskInput.alias())) {
					workerTaskInputEntity.setName(taskInput.alias());
				} else {
					workerTaskInputEntity.setName(field.getName());
				}
				String type = field.getType().getName();
				if (type.contains(".")) {
					type = type.substring(type.lastIndexOf(".") + 1);
				}
				if (StringUtils.isNotBlank(taskInput.type())) {
					type = taskInput.type();
				}
				workerTaskInputEntity.setType(type);
				workerTaskInputEntity.setRequired(taskInput.required());
				workerTaskInputEntity.setDescription(taskInput.description());
				if (StringUtils.isNotBlank(taskInput.defaultValue())) {
					workerTaskInputEntity.setDefaultValue(taskInput.defaultValue());
				}
				workerTaskInputEntities.add(workerTaskInputEntity);
			}
		});
		return workerTaskInputEntities;
	}

	public static <T extends BaseTask> Boolean visitWorkerTaskInputs(T workerTask, ICallback callback)
			throws Exception {
		return visitWorkerTaskInputs(workerTask.getClass(), callback);
	}

	private static <T extends BaseTask> Boolean visitWorkerTaskInputs(Class<? extends BaseTask> claz,
			ICallback callback) throws Exception {
		visitWorkerTaskInputs(claz.getDeclaredFields(), callback);
		Class<?> superclass = claz.getSuperclass();
		while (superclass != null) {
			visitWorkerTaskInputs(superclass.getDeclaredFields(), callback);
			superclass = superclass.getSuperclass();
		}
		return true;
	}

	private static void visitWorkerTaskInputs(Field[] fields, ICallback callback) throws Exception {
		for (Field field : fields) {
			if (field.isAnnotationPresent(TaskInput.class)) {
				callback.visit(field);
			}
		}
	}

	public static interface ICallback {
		void visit(Field field);
	}

}
