import { useState } from "react";
import Icon from "./Icon";

export default function ProductImage({ src, alt, eager = false, ...props }) {
  const [failedSrc, setFailedSrc] = useState(null);
  return src && failedSrc !== src ? (
    <img
      src={src}
      alt={alt}
      loading={eager ? "eager" : "lazy"}
      decoding="async"
      onError={() => setFailedSrc(src)}
      {...props}
    />
  ) : (
    <span className="image-placeholder">
      <Icon name="box" size={36} />
      <span>Chưa có hình ảnh</span>
    </span>
  );
}
