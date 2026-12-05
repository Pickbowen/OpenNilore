package tech.nilore.events.api;

import tech.nilore.events.api.events.Event;
import tech.nilore.events.api.events.EventStoppable;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.util.concurrent.ConcurrentHashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Map.Entry;
import java.util.Comparator;
import java.util.concurrent.CopyOnWriteArrayList;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

public final class EventManager {
   private static final Logger log = LogManager.getLogger(EventManager.class);
   private static long REGISTRATION_ORDER;
   private final Map<Class<? extends Event>, List<EventManager.MethodData>> REGISTRY_MAP = new ConcurrentHashMap<>();

   public void register(Object object) {
      for (Method method : object.getClass().getDeclaredMethods()) {
         if (!this.isMethodBad(method)) {
            this.register(method, object);
         }
      }
   }

   public void register(Object object, Class<? extends Event> eventClass) {
      for (Method method : object.getClass().getDeclaredMethods()) {
         if (!this.isMethodBad(method, eventClass)) {
            this.register(method, object);
         }
      }
   }

   public void unregister(Object object) {
      for (List<EventManager.MethodData> dataList : this.REGISTRY_MAP.values()) {
         for (EventManager.MethodData data : dataList) {
            if (data.getSource().equals(object)) {
               dataList.remove(data);
            }
         }
      }

      this.cleanMap(true);
   }

   public void unregister(Object object, Class<? extends Event> eventClass) {
      if (this.REGISTRY_MAP.containsKey(eventClass)) {
         for (EventManager.MethodData data : this.REGISTRY_MAP.get(eventClass)) {
            if (data.getSource().equals(object)) {
               this.REGISTRY_MAP.get(eventClass).remove(data);
            }
         }

         this.cleanMap(true);
      }
   }

   private void register(Method method, Object object) {
      Class<? extends Event> indexClass = (Class<? extends Event>)method.getParameterTypes()[0];
      final EventManager.MethodData data = new EventManager.MethodData(object, method,
              method.getAnnotation(EventTarget.class).value(), REGISTRATION_ORDER++);
      if (!data.getTarget().isAccessible()) {
         data.getTarget().setAccessible(true);
      }

      if (this.REGISTRY_MAP.containsKey(indexClass)) {
         if (!this.REGISTRY_MAP.get(indexClass).contains(data)) {
            this.REGISTRY_MAP.get(indexClass).add(data);
            this.sortListValue(indexClass);
         }
      } else {
         this.REGISTRY_MAP.put(indexClass, new CopyOnWriteArrayList<EventManager.MethodData>() {
            private static final long serialVersionUID = 666L;

            {
               this.add(data);
            }
         });
      }
   }

   public void removeEntry(Class<? extends Event> indexClass) {
      Iterator<Entry<Class<? extends Event>, List<EventManager.MethodData>>> mapIterator = this.REGISTRY_MAP.entrySet().iterator();

      while (mapIterator.hasNext()) {
         if (mapIterator.next().getKey().equals(indexClass)) {
            mapIterator.remove();
            break;
         }
      }
   }

   public void cleanMap(boolean onlyEmptyEntries) {
      Iterator<Entry<Class<? extends Event>, List<EventManager.MethodData>>> mapIterator = this.REGISTRY_MAP.entrySet().iterator();

      while (mapIterator.hasNext()) {
         if (!onlyEmptyEntries || mapIterator.next().getValue().isEmpty()) {
            mapIterator.remove();
         }
      }
   }

   private void sortListValue(Class<? extends Event> indexClass) {
      // Sorting by the actual value keeps listeners whose priority falls outside the named
      // constants. Rebuilding from a fixed value list silently dropped them: dispatch then ran every
      // other handler and that module never fired, with no error anywhere.
      List<EventManager.MethodData> sortedList = new CopyOnWriteArrayList<>(this.REGISTRY_MAP.get(indexClass));
      // Reference bus order: higher priority value first, and within one value the earlier
      // registration runs first. OrbitEventBus reaches the same layout by walking an ascending list
      // and inserting while `new.priority <= existing.priority`, which stops ahead of the first
      // strictly smaller entry and therefore lands after its equals. This used to reverse the order
      // term, so two handlers on the same slot ran in the opposite order to the reference project.
      sortedList.sort(Comparator.comparingInt(EventManager.MethodData::getPriority).reversed()
              .thenComparingLong(EventManager.MethodData::getOrder));
      this.REGISTRY_MAP.put(indexClass, sortedList);
   }

   private boolean isMethodBad(Method method) {
      return method.getParameterTypes().length != 1 || !method.isAnnotationPresent(EventTarget.class);
   }

   private boolean isMethodBad(Method method, Class<? extends Event> eventClass) {
      return this.isMethodBad(method) || !method.getParameterTypes()[0].equals(eventClass);
   }

   public Event call(Event event) {
      List<EventManager.MethodData> dataList = this.REGISTRY_MAP.get(event.getClass());
      if (dataList != null) {
         if (event instanceof EventStoppable stoppable) {
            for (EventManager.MethodData data : dataList) {
               this.invoke(data, event);
               if (stoppable.isStopped()) {
                  break;
               }
            }
         } else {
            for (EventManager.MethodData datax : dataList) {
               this.invoke(datax, event);
            }
         }
      }

      return event;
   }

   private void invoke(EventManager.MethodData data, Event argument) {
      try {
         data.getTarget().invoke(data.getSource(), argument);
      } catch (InvocationTargetException var4) {
         Throwable cause = var4.getCause() == null ? var4 : var4.getCause();
         log.error("Failed to invoke " + data.target + " on " + data.source, cause);
      } catch (Exception var5) {
         log.error("Failed to invoke " + data.target + " on " + data.source, var5);
      }
   }

   private static final class MethodData {
      private final Object source;
      private final Method target;
      private final byte priority;
      private final long order;

      public MethodData(Object source, Method target, byte priority, long order) {
         this.source = source;
         this.target = target;
         this.priority = priority;
         this.order = order;
      }

      public long getOrder() {
         return this.order;
      }

      public Object getSource() {
         return this.source;
      }

      public Method getTarget() {
         return this.target;
      }

      public byte getPriority() {
         return this.priority;
      }
   }
}
