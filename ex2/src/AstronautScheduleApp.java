import java.sql.*;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.util.*;

public class AstronautScheduleApp {

    static class Task {
        private int id;
        private String title;
        private LocalTime startTime;
        private LocalTime endTime;
        private String priority;
        private boolean completed;

        public Task(String title, LocalTime start, LocalTime end, String priority) {
            this.title = title;
            this.startTime = start;
            this.endTime = end;
            this.priority = priority;
            this.completed = false;
        }

        public Task(int id, String title, LocalTime start, LocalTime end, String priority, boolean completed) {
            this(title, start, end, priority);
            this.id = id;
            this.completed = completed;
        }

        public int getId() { return id; }
        public String getTitle() { return title; }
        public LocalTime getStartTime() { return startTime; }
        public LocalTime getEndTime() { return endTime; }
        public String getPriority() { return priority; }
        public boolean isCompleted() { return completed; }

        @Override
        public String toString() {
            return String.format("%s - %s: %s [%s] %s",
                    startTime, endTime, title, priority, completed ? "(Done)" : "");
        }
    }

    static class TaskFactory {
        public static Task create(String title, LocalTime start, LocalTime end, String priority) {
            return new Task(title, start, end, priority);
        }
    }

    interface Observer {
        void onTaskAdded(Task t);
        void onTaskRemoved(Task t);
        void onConflict(Task existing, Task newTask);
    }

    static class ConsoleObserver implements Observer {
        @Override
        public void onTaskAdded(Task t) {
            System.out.println("✅ Task added: " + t.getTitle());
        }

        @Override
        public void onTaskRemoved(Task t) {
            System.out.println("🗑️ Task removed: " + t.getTitle());
        }

        @Override
        public void onConflict(Task existing, Task newTask) {
            System.out.println("⚠️ Conflict: '" + newTask.getTitle() +
                    "' overlaps with existing task '" + existing.getTitle() + "'");
        }
    }

    static class DBHelper {
        private static final String URL = "jdbc:mysql://localhost:3306/astronaut_schedule";
        private static final String USER = "arun";       
        private static final String PASS = "arun";           

        public static Connection getConnection() throws SQLException {
            return DriverManager.getConnection(URL, USER, PASS);
        }
    }

    static class TaskDAO {

        public void insert(Task t) throws SQLException {
            String sql = "INSERT INTO tasks (title, start_time, end_time, priority, completed) VALUES (?, ?, ?, ?, ?)";
            try (Connection c = DBHelper.getConnection();
                 PreparedStatement ps = c.prepareStatement(sql, Statement.RETURN_GENERATED_KEYS)) {
                ps.setString(1, t.getTitle());
                ps.setTime(2, Time.valueOf(t.getStartTime()));
                ps.setTime(3, Time.valueOf(t.getEndTime()));
                ps.setString(4, t.getPriority());
                ps.setBoolean(5, t.isCompleted());
                ps.executeUpdate();
            }
        }

        public void deleteByTitle(String title) throws SQLException {
            String sql = "DELETE FROM tasks WHERE title = ?";
            try (Connection c = DBHelper.getConnection();
                 PreparedStatement ps = c.prepareStatement(sql)) {
                ps.setString(1, title);
                ps.executeUpdate();
            }
        }

        public List<Task> findAll() throws SQLException {
            List<Task> list = new ArrayList<>();
            String sql = "SELECT * FROM tasks ORDER BY start_time";
            try (Connection c = DBHelper.getConnection();
                 PreparedStatement ps = c.prepareStatement(sql);
                 ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    list.add(new Task(
                            rs.getInt("id"),
                            rs.getString("title"),
                            rs.getTime("start_time").toLocalTime(),
                            rs.getTime("end_time").toLocalTime(),
                            rs.getString("priority"),
                            rs.getBoolean("completed")
                    ));
                }
            }
            return list;
        }

        public Task findByTitle(String title) throws SQLException {
            String sql = "SELECT * FROM tasks WHERE title = ?";
            try (Connection c = DBHelper.getConnection();
                 PreparedStatement ps = c.prepareStatement(sql)) {
                ps.setString(1, title);
                try (ResultSet rs = ps.executeQuery()) {
                    if (rs.next()) {
                        return new Task(
                                rs.getInt("id"),
                                rs.getString("title"),
                                rs.getTime("start_time").toLocalTime(),
                                rs.getTime("end_time").toLocalTime(),
                                rs.getString("priority"),
                                rs.getBoolean("completed")
                        );
                    }
                }
            }
            return null;
        }
    }

    static class ScheduleManager {
        private static ScheduleManager instance;
        private final TaskDAO dao = new TaskDAO();
        private final List<Observer> observers = new ArrayList<>();

        private ScheduleManager() {}

        public static synchronized ScheduleManager getInstance() {
            if (instance == null) instance = new ScheduleManager();
            return instance;
        }

        public void register(Observer o) { observers.add(o); }

        public boolean addTask(Task t) throws SQLException {
            List<Task> existing = dao.findAll();
            for (Task ex : existing) {
                if (overlaps(ex, t)) {
                    for (Observer o : observers) o.onConflict(ex, t);
                    return false;
                }
            }
            dao.insert(t);
            for (Observer o : observers) o.onTaskAdded(t);
            return true;
        }

        public boolean removeTask(String title) throws SQLException {
            Task t = dao.findByTitle(title);
            if (t == null) return false;
            dao.deleteByTitle(title);
            for (Observer o : observers) o.onTaskRemoved(t);
            return true;
        }

        public List<Task> getTasks() throws SQLException {
            return dao.findAll();
        }

        private boolean overlaps(Task a, Task b) {
            LocalTime s1 = a.getStartTime(), e1 = a.getEndTime();
            LocalTime s2 = b.getStartTime(), e2 = b.getEndTime();
            return !(e1.compareTo(s2) <= 0 || e2.compareTo(s1) <= 0);
        }
    }

    public static void main(String[] args) {
        Scanner sc = new Scanner(System.in);
        ScheduleManager manager = ScheduleManager.getInstance();
        manager.register(new ConsoleObserver());
        DateTimeFormatter fmt = DateTimeFormatter.ofPattern("HH:mm");

        System.out.println("🧑‍🚀 Astronaut Daily Schedule Organizer");
        while (true) {
            System.out.println("\nMenu:");
            System.out.println("1. Add Task");
            System.out.println("2. Remove Task");
            System.out.println("3. View Tasks");
            System.out.println("4. Exit");
            System.out.print("> ");
            String choice = sc.nextLine().trim();

            try {
                switch (choice) {
                    case "1" -> {
                        System.out.print("Enter title: ");
                        String title = sc.nextLine();
                        System.out.print("Start time (HH:mm): ");
                        LocalTime start = LocalTime.parse(sc.nextLine(), fmt);
                        System.out.print("End time (HH:mm): ");
                        LocalTime end = LocalTime.parse(sc.nextLine(), fmt);
                        if (end.isBefore(start)) {
                            System.out.println("❌ End time must be after start time!");
                            break;
                        }
                        System.out.print("Priority (High/Medium/Low): ");
                        String pr = sc.nextLine();
                        Task t = TaskFactory.create(title, start, end, pr);
                        manager.addTask(t);
                    }

                    case "2" -> {
                        System.out.print("Enter title to remove: ");
                        String title = sc.nextLine();
                        if (!manager.removeTask(title))
                            System.out.println("❌ Task not found.");
                    }

                    case "3" -> {
                        List<Task> list = manager.getTasks();
                        if (list.isEmpty()) System.out.println("No tasks scheduled.");
                        else list.forEach(System.out::println);
                    }

                    case "4" -> {
                        System.out.println("👋 Goodbye!");
                        return;
                    }

                    default -> System.out.println("Invalid choice.");
                }
            } catch (Exception e) {
                System.out.println("⚠️ Error: " + e.getMessage());
                e.printStackTrace();
            }
        }
    }
}
