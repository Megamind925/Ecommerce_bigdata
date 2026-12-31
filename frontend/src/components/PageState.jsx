import Icon from "./Icon";

export default function PageState({
  title,
  description,
  icon = "box",
  action,
  children,
}) {
  return (
    <div className="page-state" role={icon === "refresh" ? "alert" : undefined}>
      <span className="state-icon">
        <Icon name={icon} size={30} />
      </span>
      <h3>{title}</h3>
      <p>{description}</p>
      {action && (
        <button
          className="button button-primary"
          type="button"
          onClick={action}
        >
          Thử lại <Icon name="refresh" size={16} />
        </button>
      )}
      {children}
    </div>
  );
}
